package pl.miloszgilga.iha.relay.server.db.core.repository

import java.time.Instant

private data class Entry(val userId: Long, var expiresAt: Instant)

internal class InMemorySessionRepository(private val userRepository: UserRepository) : SessionRepository {
  private val sessions = mutableMapOf<String, Entry>()

  override fun createSession(sessionId: String, userId: Long, expiresAt: Instant): Boolean {
    sessions[sessionId] = Entry(userId, expiresAt)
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

  override fun updateSessionTime(sessionId: String, newExpiresAt: Instant): Boolean {
    val entry = sessions[sessionId] ?: return false
    entry.expiresAt = newExpiresAt
    return true
  }

  override fun destroySession(sessionId: String): Boolean = sessions.remove(sessionId) != null

  override fun removeExpired() {
    val now = Instant.now()
    sessions.entries.removeIf { it.value.expiresAt.isBefore(now) }
  }
}
