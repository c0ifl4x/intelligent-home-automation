package pl.miloszgilga.iha.relay.server.db.core

import com.zaxxer.hikari.HikariConfig
import io.github.oshai.kotlinlogging.KotlinLogging
import org.jdbi.v3.core.Handle
import org.jdbi.v3.core.Jdbi
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteOpenMode
import pl.miloszgilga.iha.relay.server.db.DbConnectionPool

private val log = KotlinLogging.logger {}

internal object TransactionContext {
  private val currentHandle = ThreadLocal<Handle?>()

  fun current(): Handle? = currentHandle.get()

  inline fun <T> withHandle(handle: Handle, block: () -> T): T {
    val previous = currentHandle.get()
    currentHandle.set(handle)
    return try {
      block()
    } finally {
      if (previous != null) {
        currentHandle.set(previous)
      } else {
        currentHandle.remove()
      }
    }
  }
}

internal interface TransactionRunner {
  fun <T> inTransaction(block: () -> T): T
}

internal class SQLiteConnectionPool(
  dbPath: String,
  migrationLocation: String,
  private val readPoolSize: Int,
) : DbConnectionPool(dbPath, migrationLocation), TransactionRunner {

  lateinit var writeJdbi: Jdbi
    private set

  lateinit var readJdbi: Jdbi
    private set

  override fun <T> inTransaction(block: () -> T): T {
    if (TransactionContext.current() != null) {
      return block()
    }
    return writeJdbi.inTransaction<T, RuntimeException> { handle ->
      TransactionContext.withHandle(handle, block)
    }
  }

  override fun init() {
    val writeDataSource = createDataSource(
      createBaseConfig(poolName = "sqlite-write-pool", maxSize = 1).apply {
        addDataSourceProperty(SQLiteConfig.Pragma.TRANSACTION_MODE.pragmaName, "IMMEDIATE")
      }
    )
    runFlywayMigrations(writeDataSource)
    val readOnlyFlags = SQLiteOpenMode.READONLY.flag or SQLiteOpenMode.OPEN_URI.flag
    val readDataSource = createDataSource(
      createBaseConfig(poolName = "sqlite-read-pool", maxSize = readPoolSize).apply {
        isReadOnly = true
        addDataSourceProperty(SQLiteConfig.Pragma.OPEN_MODE.pragmaName, readOnlyFlags.toString())
      }
    )
    writeJdbi = createJdbi(writeDataSource)
    readJdbi = createJdbi(readDataSource)
    log.info { "SQLite connection pools initialized (read=$readPoolSize, write=1)" }
  }

  inline fun <reified T : Any> onDemandReadDao(): T = readJdbi.onDemand(T::class.java)

  inline fun <reified T : Any> onDemandWriteDao(): T = writeJdbi.onDemand(T::class.java)

  private fun createBaseConfig(poolName: String, maxSize: Int): HikariConfig = HikariConfig().apply {
    this.poolName = poolName
    jdbcUrl = "jdbc:sqlite:$dbPath"
    driverClassName = "org.sqlite.JDBC"
    maximumPoolSize = maxSize
    addDataSourceProperty(SQLiteConfig.Pragma.JOURNAL_MODE.pragmaName, "WAL")
    addDataSourceProperty(SQLiteConfig.Pragma.FOREIGN_KEYS.pragmaName, "ON")
    addDataSourceProperty(SQLiteConfig.Pragma.SYNCHRONOUS.pragmaName, "NORMAL")
    addDataSourceProperty(SQLiteConfig.Pragma.BUSY_TIMEOUT.pragmaName, "5000")
  }
}

