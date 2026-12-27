package pl.miloszgilga.iha.relay.server.db.core.repository

import io.github.oshai.kotlinlogging.Level
import org.jdbi.v3.sqlobject.statement.SqlQuery
import org.jdbi.v3.sqlobject.statement.SqlUpdate
import pl.miloszgilga.iha.relay.server.db.core.JdbiRepository
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
import pl.miloszgilga.iha.relay.server.db.core.lazyReadDao
import pl.miloszgilga.iha.relay.server.db.core.lazyWriteDao
import java.time.Instant

internal interface PairedDeviceRepository {
  fun saveDeviceSecret(mac: String, secret: ByteArray)

  fun findDeviceSecret(mac: String): ByteArray?

  fun deleteDevice(mac: String)
}

internal interface PairedDeviceSqlObject {
  @SqlUpdate(
    """
    INSERT INTO _paired_devices (mac, secret, paired_at_utc)
    VALUES (:mac, :secret, :pairedAtUtc)
    ON CONFLICT(mac) DO UPDATE SET
      secret = excluded.secret,
      paired_at_utc = excluded.paired_at_utc
    """
  )
  fun upsertDevice(mac: String, secret: ByteArray, pairedAtUtc: Long): Int

  @SqlQuery("SELECT secret FROM _paired_devices WHERE mac = :mac")
  fun findSecretByMac(mac: String): ByteArray?

  @SqlUpdate("DELETE FROM _paired_devices WHERE mac = :mac")
  fun deleteByMac(mac: String): Int
}

internal class JdbiPairedDeviceRepository(
  pool: SQLiteConnectionPool,
) : JdbiRepository<PairedDeviceSqlObject>(
  daoClass = PairedDeviceSqlObject::class,
  readDelegate = pool.lazyReadDao(),
  writeDelegate = pool.lazyWriteDao(),
), PairedDeviceRepository {

  override fun saveDeviceSecret(mac: String, secret: ByteArray) {
    val normalizedMac = mac.lowercase()
    executeUpdate(
      successMessage = { "Saved paired device secret for MAC: $normalizedMac" },
      errorMessage = { "Unable to save device secret for MAC: $normalizedMac" },
    ) { upsertDevice(normalizedMac, secret, Instant.now().toEpochMilli()) }
  }

  override fun findDeviceSecret(mac: String): ByteArray? {
    val normalizedMac = mac.lowercase()
    return queryOrNull(
      errorMessage = { "Unable to find device secret for MAC: $normalizedMac" },
      onFoundLog = { "Found device secret for MAC: $normalizedMac" },
      onNotFoundLog = { "Device secret not found for MAC: $normalizedMac" },
    ) { findSecretByMac(normalizedMac) }
  }

  override fun deleteDevice(mac: String) {
    val normalizedMac = mac.lowercase()
    executeUpdate(
      logLevel = Level.WARN,
      notFoundLogLevel = Level.DEBUG,
      successMessage = { "Deleted paired device with MAC: $normalizedMac" },
      notFoundMessage = { "Device delete skipped - MAC: $normalizedMac was not found" },
      errorMessage = { "Unable to delete paired device with MAC: $normalizedMac" },
    ) { deleteByMac(normalizedMac) }
  }
}
