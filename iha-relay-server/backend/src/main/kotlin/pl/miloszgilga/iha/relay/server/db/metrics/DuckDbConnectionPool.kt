package pl.miloszgilga.iha.relay.server.db.metrics

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.github.oshai.kotlinlogging.KotlinLogging
import org.duckdb.DuckDBAppender
import org.duckdb.DuckDBConnection
import org.jdbi.v3.core.Jdbi
import pl.miloszgilga.iha.relay.server.db.DbConnectionPool

private val log = KotlinLogging.logger {}

internal class DuckDbConnectionPool(
  dbPath: String,
  migrationLocation: String,
  private val maximumPoolSize: Int,
  private val memoryLimit: String,
) : DbConnectionPool(dbPath, migrationLocation) {

  private lateinit var dataSource: HikariDataSource

  lateinit var jdbi: Jdbi
    private set

  override fun init() {
    val config = HikariConfig().apply {
      poolName = "duckdb-metrics-pool"
      jdbcUrl = "jdbc:duckdb:$dbPath"
      driverClassName = "org.duckdb.DuckDBDriver"
      maximumPoolSize = this@DuckDbConnectionPool.maximumPoolSize
      addDataSourceProperty("memory_limit", memoryLimit)
      addDataSourceProperty("threads", "2")
    }
    dataSource = createDataSource(config)
    runFlywayMigrations(dataSource)
    jdbi = createJdbi(dataSource)
    log.info { "DuckDB connection pool initialized (maxPoolSize=$maximumPoolSize, memoryLimit=$memoryLimit)" }
  }

  inline fun <reified T : Any> onDemandDao(): T = jdbi.onDemand(T::class.java)

  fun withAppender(schema: String = "main", table: String, block: (DuckDBAppender) -> Unit) {
    dataSource.connection.use { connection ->
      val duckConnection = connection.unwrap(DuckDBConnection::class.java)
      duckConnection.createAppender(schema, table).use { appender ->
        block(appender)
      }
    }
  }
}
