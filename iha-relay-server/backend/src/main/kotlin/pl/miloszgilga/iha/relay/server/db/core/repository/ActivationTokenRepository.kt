package pl.miloszgilga.iha.relay.server.db.core.repository

import io.github.oshai.kotlinlogging.Level
import org.jdbi.v3.sqlobject.statement.SqlQuery
import org.jdbi.v3.sqlobject.statement.SqlUpdate
import pl.miloszgilga.iha.relay.server.db.core.JdbiRepository
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
import pl.miloszgilga.iha.relay.server.db.core.lazyReadDao
import pl.miloszgilga.iha.relay.server.db.core.lazyWriteDao

internal enum class ActivationTokenPurpose {
  CREATE_ACCOUNT,
  REVOKE_PASSWORD,
  ;
}

internal data class ActivationTokenRecord(
  val id: Long,
  val userId: Long,
  val tokenHash: String,
  val purpose: String,
  val expiresAtUtc: Long,
  val usedAtUtc: Long?,
)

internal interface ActivationTokenRepository {
  fun invalidateActiveTokensForUser(userId: Long, nowEpochMilli: Long)

  fun createToken(
    userId: Long,
    tokenHash: String,
    purpose: ActivationTokenPurpose,
    expiresAtUtc: Long,
    createdAtUtc: Long,
  ): Boolean

  fun findValidToken(tokenHash: String, nowEpochMilli: Long): ActivationTokenRecord?

  fun consumeToken(tokenId: Long, usedAtUtc: Long): Boolean

  fun deleteExpiredOrUsed(cutoffEpochMilli: Long)
}

internal interface ActivationTokenSqlObject {
  @SqlUpdate(
    """
    DELETE FROM _account_activation_tokens
    WHERE user_id = :userId AND used_at_utc IS NULL
    """,
  )
  fun deleteActiveTokensForUser(userId: Long): Int

  @SqlUpdate(
    """
    INSERT INTO _account_activation_tokens (
      user_id, token_hash, purpose, expires_at_utc, used_at_utc, created_at_utc
    ) VALUES (
      :userId, :tokenHash, :purpose, :expiresAtUtc, NULL, :createdAtUtc
    )
    """
  )
  fun insertToken(
    userId: Long,
    tokenHash: String,
    purpose: String,
    expiresAtUtc: Long,
    createdAtUtc: Long,
  ): Int

  @SqlQuery(
    """
    SELECT id, user_id, token_hash, purpose, expires_at_utc, used_at_utc
    FROM _account_activation_tokens
    WHERE token_hash = :tokenHash
      AND used_at_utc IS NULL
      AND expires_at_utc > :nowEpochMilli
    """
  )
  fun findValidToken(tokenHash: String, nowEpochMilli: Long): ActivationTokenRecord?

  @SqlUpdate(
    """
    UPDATE _account_activation_tokens
    SET used_at_utc = :usedAtUtc
    WHERE id = :tokenId AND used_at_utc IS NULL
    """
  )
  fun consumeToken(tokenId: Long, usedAtUtc: Long): Int

  @SqlUpdate(
    """
    DELETE FROM _account_activation_tokens
    WHERE expires_at_utc < :cutoffEpochMilli OR used_at_utc IS NOT NULL
    """
  )
  fun deleteExpiredOrUsed(cutoffEpochMilli: Long): Int
}

internal class JdbiActivationTokenRepository(
  pool: SQLiteConnectionPool,
) : JdbiRepository<ActivationTokenSqlObject>(
  daoClass = ActivationTokenSqlObject::class,
  readDelegate = pool.lazyReadDao(),
  writeDelegate = pool.lazyWriteDao(),
),
  ActivationTokenRepository {

  override fun invalidateActiveTokensForUser(userId: Long, nowEpochMilli: Long) {
    executeBatchUpdate(
      logLevel = Level.DEBUG,
      successMessage = { affected -> "Invalidated $affected active activation token(s) for user $userId" },
      noAffectedMessage = { "No active activation tokens to invalidate for user $userId" },
      errorMessage = { "Failed to invalidate activation tokens for user $userId" },
    ) { deleteActiveTokensForUser(userId) }
  }

  override fun createToken(
    userId: Long,
    tokenHash: String,
    purpose: ActivationTokenPurpose,
    expiresAtUtc: Long,
    createdAtUtc: Long,
  ): Boolean = executeUpdate(
    successMessage = { "Created activation token ($purpose) for user $userId" },
    errorMessage = { "Failed to create activation token for user $userId" },
  ) { insertToken(userId, tokenHash, purpose.name, expiresAtUtc, createdAtUtc) }

  override fun findValidToken(tokenHash: String, nowEpochMilli: Long): ActivationTokenRecord? = queryOrNull(
    errorMessage = { "Failed to look up activation token" },
    onFoundLog = { record -> "Found valid activation token id=${record.id} for user=${record.userId}" },
  ) { findValidToken(tokenHash, nowEpochMilli) }

  override fun consumeToken(tokenId: Long, usedAtUtc: Long): Boolean = executeUpdate(
    successMessage = { "Consumed activation token id=$tokenId" },
    notFoundMessage = { "Activation token id=$tokenId already consumed or missing" },
    errorMessage = { "Failed to consume activation token id=$tokenId" },
  ) { consumeToken(tokenId, usedAtUtc) }

  override fun deleteExpiredOrUsed(cutoffEpochMilli: Long) {
    executeBatchUpdate(
      logLevel = Level.INFO,
      successMessage = { affected -> "Cleaned up $affected activation token(s)" },
      noAffectedMessage = { "No activation tokens to clean up" },
      errorMessage = { "Failed to clean up activation tokens" },
    ) { deleteExpiredOrUsed(cutoffEpochMilli) }
  }
}
