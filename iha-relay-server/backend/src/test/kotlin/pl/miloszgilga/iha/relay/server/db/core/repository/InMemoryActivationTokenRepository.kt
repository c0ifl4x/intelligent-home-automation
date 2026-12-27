package pl.miloszgilga.iha.relay.server.db.core.repository

private data class StoredToken(
  val record: ActivationTokenRecord,
  val createdAtUtc: Long,
)

internal class InMemoryActivationTokenRepository : ActivationTokenRepository {
  private val tokens = mutableMapOf<Long, StoredToken>()
  private var nextId = 1L

  override fun invalidateActiveTokensForUser(userId: Long, nowEpochMilli: Long) {
    tokens.entries.removeIf { (_, entry) ->
      entry.record.userId == userId && entry.record.usedAtUtc == null
    }
  }

  override fun createToken(
    userId: Long,
    tokenHash: String,
    purpose: ActivationTokenPurpose,
    expiresAtUtc: Long,
    createdAtUtc: Long
  ): Boolean {
    val id = nextId++
    val record = ActivationTokenRecord(
      id = id,
      userId = userId,
      tokenHash = tokenHash,
      purpose = purpose.name,
      expiresAtUtc = expiresAtUtc,
      usedAtUtc = null,
    )
    tokens[id] = StoredToken(record = record, createdAtUtc = createdAtUtc)
    return true
  }

  override fun findValidToken(tokenHash: String, nowEpochMilli: Long): ActivationTokenRecord? = tokens.values
    .map { it.record }
    .firstOrNull { record ->
      record.tokenHash == tokenHash &&
        record.usedAtUtc == null &&
        record.expiresAtUtc > nowEpochMilli
    }

  override fun consumeToken(tokenId: Long, usedAtUtc: Long): Boolean {
    val current = tokens[tokenId] ?: return false
    if (current.record.usedAtUtc != null) {
      return false
    }
    tokens[tokenId] = current.copy(record = current.record.copy(usedAtUtc = usedAtUtc))
    return true
  }

  override fun deleteExpiredOrUsed(cutoffEpochMilli: Long) {
    tokens.entries.removeIf { (_, entry) ->
      entry.record.usedAtUtc != null || entry.record.expiresAtUtc < cutoffEpochMilli
    }
  }
}
