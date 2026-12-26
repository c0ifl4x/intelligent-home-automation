package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import java.time.Instant

private val log = KotlinLogging.logger {}

internal data class UserSessionItem(
  val sessionId: String,
  val isCurrent: Boolean,
  val createdAt: Instant,
  val expiresAt: Instant,
  val userAgent: String?,
)

internal data class UserSessionsResult(
  val currentSessionId: String,
  val sessions: List<UserSessionItem>,
)

internal interface SessionService {
  fun getActiveSessions(userId: Long, currentSessionId: String): UserSessionsResult

  fun revokeSession(userId: Long, currentSessionId: String, targetSessionId: String)

  fun revokeOtherSessions(userId: Long, currentSessionId: String): Int
}

internal class SessionServiceImpl(private val sessionRepository: SessionRepository) : SessionService {
  override fun getActiveSessions(userId: Long, currentSessionId: String): UserSessionsResult {
    val items = sessionRepository.getActiveSessionsByUserId(userId)
      .map { record ->
        UserSessionItem(
          sessionId = record.sessionId,
          isCurrent = record.sessionId == currentSessionId,
          createdAt = Instant.ofEpochMilli(record.createdAtUtc),
          expiresAt = Instant.ofEpochMilli(record.expiredAtUtc),
          userAgent = record.userAgent,
        )
      }
      .sortedWith(
        compareBy<UserSessionItem> { if (it.isCurrent) 0 else 1 }
          .thenByDescending { it.createdAt },
      )

    return UserSessionsResult(
      currentSessionId = currentSessionId,
      sessions = items,
    )
  }

  override fun revokeSession(userId: Long, currentSessionId: String, targetSessionId: String) {
    if (targetSessionId == currentSessionId) {
      log.warn { "Rejected self-session revoke for user id=$userId (session=$targetSessionId)" }
      throw ForbiddenUserActionException(
        action = "revoke_session",
        reason = "cannot_revoke_current_session",
      )
    }
    val removed = sessionRepository.destroySessionForUser(
      sessionId = targetSessionId,
      userId = userId,
    )
    if (!removed) {
      throw ServiceOperationException(reason = "session_not_found")
    }
  }

  override fun revokeOtherSessions(userId: Long, currentSessionId: String): Int =
    sessionRepository.destroyOtherSessionsForUser(
      userId = userId,
      currentSessionId = currentSessionId,
    )
}
