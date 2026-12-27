package pl.miloszgilga.iha.relay.server.db.core

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.oshai.kotlinlogging.Level
import kotlin.reflect.KClass

internal inline fun <reified T : Any> SQLiteConnectionPool.lazyReadDao(): Lazy<T> =
  lazy { onDemandReadDao<T>() }

internal inline fun <reified T : Any> SQLiteConnectionPool.lazyWriteDao(): Lazy<T> =
  lazy { onDemandWriteDao<T>() }

internal abstract class JdbiRepository<T : Any>(
  private val daoClass: KClass<T>,
  readDelegate: Lazy<T>,
  writeDelegate: Lazy<T>,
) {
  protected val log = KotlinLogging.logger(this::class.java.name)
  protected val readQueries: T by readDelegate
  protected val writeQueries: T by writeDelegate

  protected val activeReadQueries: T
    get() = TransactionContext.current()?.attach(daoClass.java) ?: readQueries

  protected val activeWriteQueries: T
    get() = TransactionContext.current()?.attach(daoClass.java) ?: writeQueries

  protected inline fun <R : Any> queryOrNull(
    rethrow: Boolean = TransactionContext.current() != null,
    crossinline errorMessage: () -> String,
    crossinline onFoundLog: (R) -> String? = { null },
    noinline onNotFoundLog: (() -> String)? = null,
    block: T.() -> R?,
  ): R? = runCatching {
    activeReadQueries.block()
  }.onSuccess { result ->
    when {
      result != null -> onFoundLog(result)?.let { msg -> log.debug { msg } }
      onNotFoundLog != null -> log.debug { onNotFoundLog() }
    }
  }.onFailure { ex ->
    log.error(ex) { errorMessage() }
  }.fold(
    onSuccess = { it },
    onFailure = { ex ->
      if (rethrow) {
        throw ex
      }
      null
    },
  )

  protected inline fun <R> queryOrDefault(
    default: R,
    rethrow: Boolean = TransactionContext.current() != null,
    crossinline errorMessage: () -> String,
    crossinline onSuccessLog: (R) -> String? = { null },
    block: T.() -> R,
  ): R = runCatching {
    activeReadQueries.block()
  }.onSuccess { result ->
    onSuccessLog(result)?.let { msg -> log.debug { msg } }
  }.onFailure { ex ->
    log.error(ex) { errorMessage() }
  }.fold(
    onSuccess = { it },
    onFailure = { ex ->
      if (rethrow) {
        throw ex
      }
      default
    },
  )

  protected inline fun <R> queryList(
    logLevel: Level = Level.DEBUG,
    rethrow: Boolean = TransactionContext.current() != null,
    crossinline errorMessage: () -> String,
    crossinline onSuccessLog: (List<R>) -> String? = { null },
    block: T.() -> List<R>,
  ): List<R> = runCatching {
    activeReadQueries.block()
  }.onSuccess { result ->
    onSuccessLog(result)?.let { msg -> log.at(logLevel) { message = msg } }
  }.onFailure { ex ->
    log.error(ex) { errorMessage() }
  }.fold(
    onSuccess = { it },
    onFailure = { ex ->
      if (rethrow) {
        throw ex
      }
      emptyList()
    },
  )

  protected inline fun executeUpdate(
    logLevel: Level = Level.INFO,
    notFoundLogLevel: Level = Level.WARN,
    notFoundReturnsTrue: Boolean = false,
    rethrow: Boolean = TransactionContext.current() != null,
    crossinline successMessage: () -> String,
    noinline notFoundMessage: (() -> String)? = null,
    crossinline errorMessage: () -> String,
    block: T.() -> Int,
  ): Boolean = runCatching {
    activeWriteQueries.block() > 0
  }.onSuccess { updated ->
    when {
      updated -> log.at(logLevel) { message = successMessage() }
      notFoundMessage != null -> log.at(notFoundLogLevel) { message = notFoundMessage() }
    }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.fold(
    onSuccess = { updated -> updated || notFoundReturnsTrue },
    onFailure = { ex ->
      if (rethrow) {
        throw ex
      }
      false
    },
  )

  protected inline fun executeBatchUpdate(
    logLevel: Level = Level.WARN,
    noAffectedLogLevel: Level = Level.DEBUG,
    rethrow: Boolean = TransactionContext.current() != null,
    crossinline successMessage: (Int) -> String,
    noinline noAffectedMessage: (() -> String)? = null,
    crossinline errorMessage: () -> String,
    block: T.() -> Int,
  ): Int = runCatching {
    activeWriteQueries.block()
  }.onSuccess { affected ->
    when {
      affected > 0 || noAffectedMessage == null -> log.at(logLevel) { message = successMessage(affected) }
      else -> log.at(noAffectedLogLevel) { message = noAffectedMessage() }
    }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.fold(
    onSuccess = { it },
    onFailure = { ex ->
      if (rethrow) {
        throw ex
      }
      0
    },
  )
}
