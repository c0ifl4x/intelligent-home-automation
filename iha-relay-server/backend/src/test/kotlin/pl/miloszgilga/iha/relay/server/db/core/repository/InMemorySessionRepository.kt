package pl.miloszgilga.iha.relay.server.db.core.repository

import java.time.Instant

private data class Entry(
  val sessionId: String,
  val userId: Long,
  val createdAt: Instant,
  var expiresAt: Instant,
  val userAgent: String?,
)

internal class InMemorySessionRepository(private val userRepository: UserRepository) : SessionRepository {
  private val sessions = mutableMapOf<String, Entry>()

  override fun createSession(
    sessionId: String,
    userId: Long,
    createdAt: Instant,
    expiresAt: Instant,
    userAgent: String?,
  ): Boolean {
    sessions[sessionId] = Entry(
      sessionId = sessionId,
      userId = userId,
      createdAt = createdAt,
      expiresAt = expiresAt,
      userAgent = userAgent,
    )
    return true
  }

  override fun getSession(sessionId: String): UserDetails? {
    val entry = sessions[sessionId] ?: return null
    if (entry.expiresAt.isBefore(Instant.now())) {
      sessions.remove(sessionId)
      return null
    }
    return userRepository.getUserDetails(entry.userId)
  }

  override fun getActiveSessionsByUserId(userId: Long): List<SessionRecord> {
    val now = Instant.now()
    return sessions.values
      .filter { it.userId == userId && !it.expiresAt.isBefore(now) }
      .sortedWith(compareByDescending<Entry> { it.createdAt }.thenByDescending { it.expiresAt })
      .map { entry ->
        SessionRecord(
          sessionId = entry.sessionId,
          userId = entry.userId,
          createdAtUtc = entry.createdAt.toEpochMilli(),
          expiredAtUtc = entry.expiresAt.toEpochMilli(),
          userAgent = entry.userAgent,
        )
      }
  }

  override fun updateSessionTime(sessionId: String, newExpiresAt: Instant): Boolean {
    val entry = sessions[sessionId] ?: return false
    entry.expiresAt = newExpiresAt
    return true
  }

  override fun destroySession(sessionId: String): Boolean = sessions.remove(sessionId) != null

  override fun destroySessionForUser(sessionId: String, userId: Long): Boolean {
    val entry = sessions[sessionId] ?: return false
    if (entry.userId != userId) {
      return false
    }
    return sessions.remove(sessionId) != null
  }

  override fun destroyOtherSessionsForUser(userId: Long, currentSessionId: String): Int {
    val toRemove = sessions.values
      .filter { it.userId == userId && it.sessionId != currentSessionId }
      .map { it.sessionId }
    toRemove.forEach { sessions.remove(it) }
    return toRemove.size
  }

  override fun removeExpired() {
    val now = Instant.now()
    sessions.entries.removeIf { it.value.expiresAt.isBefore(now) }
  }
}
