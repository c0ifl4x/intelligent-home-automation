package pl.miloszgilga.iha.relay.server.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.github.oshai.kotlinlogging.KotlinLogging
import org.flywaydb.core.Flyway
import org.jdbi.v3.core.Jdbi
import org.jdbi.v3.core.kotlin.KotlinPlugin
import org.jdbi.v3.sqlobject.SqlObjectPlugin
import org.jdbi.v3.sqlobject.kotlin.KotlinSqlObjectPlugin
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import java.io.File
import javax.sql.DataSource

private val log = KotlinLogging.logger {}

internal abstract class DbConnectionPool(
  protected val dbPath: String,
  private val migrationLocation: String
) : ComponentLifecycle {

  private val dataSources = mutableListOf<HikariDataSource>()

  init {
    log.debug { "Configuring ${this::class.simpleName} at: $dbPath" }
    createMissingDir(dbPath)
  }

  final override fun close() {
    dataSources.asReversed().forEach { ds ->
      if (!ds.isClosed) {
        ds.close()
        log.info { "Closed connection pool: ${ds.poolName}" }
      }
    }
    dataSources.clear()
  }

  protected fun createDataSource(config: HikariConfig): HikariDataSource = HikariDataSource(config).also {
    dataSources.add(it)
  }

  protected fun createJdbi(dataSource: DataSource): Jdbi = Jdbi.create(dataSource).apply {
    installPlugin(KotlinPlugin())
    installPlugin(SqlObjectPlugin())
    installPlugin(KotlinSqlObjectPlugin())
  }

  protected fun runFlywayMigrations(dataSource: DataSource) {
    val result = Flyway.configure()
      .dataSource(dataSource)
      .locations(migrationLocation)
      .load()
      .migrate()
    log.info { "Flyway migrations completed for '$dbPath' (executed: ${result.migrationsExecuted})" }
  }

  private fun createMissingDir(path: String) {
    val parentDir = File(path).parentFile ?: return
    when {
      parentDir.exists() -> log.debug { "Directory ${parentDir.path} already exists" }
      else -> when (parentDir.mkdirs()) {
        true -> log.info { "Created missing directory structure: ${parentDir.path}" }
        false -> log.error { "Failed to create directory structure: ${parentDir.path}" }
      }
    }
  }
}
