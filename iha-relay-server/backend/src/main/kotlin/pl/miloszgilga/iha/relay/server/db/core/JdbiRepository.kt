package pl.miloszgilga.iha.relay.server.db.core

import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.oshai.kotlinlogging.Level

internal inline fun <reified T : Any> SQLiteConnectionPool.lazyReadDao(): Lazy<T> =
  lazy { onDemandReadDao<T>() }

internal inline fun <reified T : Any> SQLiteConnectionPool.lazyWriteDao(): Lazy<T> =
  lazy { onDemandWriteDao<T>() }

internal abstract class JdbiRepository<T : Any>(readDelegate: Lazy<T>, writeDelegate: Lazy<T>) {
  protected val log = KotlinLogging.logger(this::class.java.name)
  protected val readQueries: T by readDelegate
  protected val writeQueries: T by writeDelegate

  protected inline fun <R : Any> queryOrNull(
    crossinline errorMessage: () -> String,
    crossinline onFoundLog: (R) -> String? = { null },
    noinline onNotFoundLog: (() -> String)? = null,
    block: T.() -> R?,
  ): R? = runCatching {
    readQueries.block()
  }.onSuccess { result ->
    when {
      result != null -> onFoundLog(result)?.let { msg -> log.debug { msg } }
      onNotFoundLog != null -> log.debug { onNotFoundLog() }
    }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.getOrNull()

  protected inline fun <R> queryOrDefault(
    default: R,
    crossinline errorMessage: () -> String,
    crossinline onSuccessLog: (R) -> String? = { null },
    block: T.() -> R,
  ): R = runCatching {
    readQueries.block()
  }.onSuccess { result ->
    onSuccessLog(result)?.let { msg -> log.debug { msg } }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.getOrDefault(default)

  protected inline fun <R> queryList(
    logLevel: Level = Level.DEBUG,
    crossinline errorMessage: () -> String,
    crossinline onSuccessLog: (List<R>) -> String? = { null },
    block: T.() -> List<R>,
  ): List<R> = runCatching {
    readQueries.block()
  }.onSuccess { result ->
    onSuccessLog(result)?.let { msg -> log.at(logLevel) { message = msg } }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.getOrDefault(emptyList())

  protected inline fun executeUpdate(
    logLevel: Level = Level.INFO,
    notFoundLogLevel: Level = Level.WARN,
    notFoundReturnsTrue: Boolean = false,
    crossinline successMessage: () -> String,
    noinline notFoundMessage: (() -> String)? = null,
    crossinline errorMessage: () -> String,
    block: T.() -> Int,
  ): Boolean = runCatching {
    writeQueries.block() > 0
  }.onSuccess { updated ->
    when {
      updated -> log.at(logLevel) { message = successMessage() }
      notFoundMessage != null -> log.at(notFoundLogLevel) { message = notFoundMessage() }
    }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.map { updated ->
    updated || notFoundReturnsTrue
  }.getOrDefault(false)

  protected inline fun executeBatchUpdate(
    logLevel: Level = Level.WARN,
    noAffectedLogLevel: Level = Level.DEBUG,
    crossinline successMessage: (Int) -> String,
    noinline noAffectedMessage: (() -> String)? = null,
    crossinline errorMessage: () -> String,
    block: T.() -> Int,
  ): Int = runCatching {
    writeQueries.block()
  }.onSuccess { affected ->
    when {
      affected > 0 || noAffectedMessage == null -> log.at(logLevel) { message = successMessage(affected) }
      else -> log.at(noAffectedLogLevel) { message = noAffectedMessage() }
    }
  }.onFailure { ex ->
    log.error { "${errorMessage()}, cause: ${ex.message}" }
  }.getOrDefault(0)
}
