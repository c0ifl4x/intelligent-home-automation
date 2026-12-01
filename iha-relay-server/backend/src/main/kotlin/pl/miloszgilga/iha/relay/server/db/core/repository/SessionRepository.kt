package pl.miloszgilga.iha.relay.server.db.core.repository

import io.github.oshai.kotlinlogging.Level
import org.jdbi.v3.sqlobject.statement.SqlQuery
import org.jdbi.v3.sqlobject.statement.SqlUpdate
import pl.miloszgilga.iha.relay.server.db.core.JdbiRepository
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
import pl.miloszgilga.iha.relay.server.db.core.lazyReadDao
import pl.miloszgilga.iha.relay.server.db.core.lazyWriteDao
import java.time.Instant

internal interface SessionRepository {
  fun createSession(sessionId: String, userId: Long, expiresAt: Instant): Boolean

  fun getSession(sessionId: String): UserDetails?

  fun updateSessionTime(sessionId: String, newExpiresAt: Instant): Boolean

  fun destroySession(sessionId: String): Boolean

  fun removeExpired()
}

internal interface SessionSqlObject {
  @SqlUpdate(
    """
    INSERT INTO _sessions (session_id, expired_at_utc, user_id)
    VALUES (:sessionId, :expiredAtUtc, :userId)
    """
  )
  fun createSession(sessionId: String, expiredAtUtc: Long, userId: Long): Int

  @SqlQuery(
    """
    SELECT u.id, u.username, u.is_active, u.permissions_mask, u.is_system_account
    FROM _sessions s
    INNER JOIN _users u ON s.user_id = u.id
    WHERE s.session_id = :sessionId AND s.expired_at_utc >= :now
    """
  )
  fun getSession(sessionId: String, now: Long): UserDetails?

  @SqlUpdate("UPDATE _sessions SET expired_at_utc = :newExpiresAt WHERE session_id = :sessionId")
  fun updateSessionTime(sessionId: String, newExpiresAt: Long): Int

  @SqlUpdate("DELETE FROM _sessions WHERE session_id = :sessionId")
  fun destroySession(sessionId: String): Int

  @SqlUpdate("DELETE FROM _sessions WHERE expired_at_utc < :now")
  fun removeExpired(now: Long): Int
}

internal class JdbiSessionRepository(
  pool: SQLiteConnectionPool,
) : JdbiRepository<SessionSqlObject>(pool.lazyReadDao(), pool.lazyWriteDao()), SessionRepository {

  override fun createSession(sessionId: String, userId: Long, expiresAt: Instant): Boolean = executeUpdate(
    successMessage = { "Created session successfully for user ID: $userId" },
    errorMessage = { "Unable to create session for user: $userId" },
  ) { createSession(sessionId, expiresAt.toEpochMilli(), userId) }

  override fun getSession(sessionId: String): UserDetails? = queryOrNull(
    errorMessage = { "Unable to get session with id: $sessionId" },
    onFoundLog = { user -> "Session is VALID, user: '${user.username}', permissions mask: ${user.permissionsMask}" },
  ) { getSession(sessionId, Instant.now().toEpochMilli()) }

  override fun updateSessionTime(sessionId: String, newExpiresAt: Instant): Boolean = executeUpdate(
    logLevel = Level.DEBUG,
    notFoundLogLevel = Level.DEBUG,
    successMessage = { "Successfully extended session time for ID: $sessionId" },
    notFoundMessage = { "Failed to extend session time, session ID: $sessionId might not exist" },
    errorMessage = { "Unable to update session time for session with id: $sessionId" },
  ) { updateSessionTime(sessionId, newExpiresAt.toEpochMilli()) }

  override fun destroySession(sessionId: String): Boolean = executeUpdate(
    notFoundLogLevel = Level.DEBUG,
    notFoundReturnsTrue = true,
    successMessage = { "Destroyed session with ID: $sessionId" },
    notFoundMessage = { "Session destroy skipped - session ID: $sessionId was not found." },
    errorMessage = { "Unable to destroy session with session id: $sessionId" },
  ) { destroySession(sessionId) }

  override fun removeExpired() {
    executeBatchUpdate(
      logLevel = Level.INFO,
      successMessage = { affected -> "Cleanup completed, removed $affected expired session(s)" },
      noAffectedMessage = { "Cleanup completed, no expired sessions found." },
      errorMessage = { "Failed to execute cleanup for expired sessions" },
    ) { removeExpired(Instant.now().toEpochMilli()) }
  }
}
