package pl.miloszgilga.iha.relay.server.db.metrics

import io.github.oshai.kotlinlogging.KotlinLogging
import org.duckdb.DuckDBAppender
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val log = KotlinLogging.logger {}

internal abstract class DuckDbBatchWriter<T : Any>(
  private val duckDbPool: DuckDbConnectionPool,
  private val tableName: String,
  private val schema: String = "main",
  private val batchSize: Int = 60,
  private val flushInterval: Duration = 5.seconds,
  private val shutdownTimeout: Duration = 5.seconds,
  queueCapacity: Int = 5_000,
) : ComponentLifecycle {

  private val queue = LinkedBlockingQueue<T>(queueCapacity)
  private val running = AtomicBoolean(false)
  private var writerThread: Thread? = null

  override fun init() {
    when {
      !running.compareAndSet(false, true) -> return
    }
    writerThread = thread(
      isDaemon = false,
      name = "duckdb-batch-writer-$tableName",
    ) {
      processLoop()
    }
    log.info { "Started batch writer for '$tableName' (batchSize=$batchSize, flushInterval=$flushInterval)" }
  }

  fun enqueue(record: T) {
    when {
      !running.get() -> return
      !queue.offer(record) -> log.warn { "Batch queue for '$tableName' is full, dropping record: $record" }
    }
  }

  override fun close() {
    when {
      !running.compareAndSet(true, false) -> return
    }
    log.info { "Shutting down batch writer for '$tableName', flushing ${queue.size} remaining record(s)..." }
    writerThread?.apply {
      interrupt()
      join(shutdownTimeout.inWholeMilliseconds)
      when {
        isAlive -> log.warn { "Batch writer for '$tableName' did not terminate within $shutdownTimeout" }
      }
    }
    writerThread = null
  }

  protected abstract fun appendRow(appender: DuckDBAppender, record: T)

  private fun processLoop() {
    while (running.get() || queue.isNotEmpty()) {
      try {
        val batch = drainBatch()
        when {
          batch.isNotEmpty() -> flushBatch(batch)
        }
      } catch (_: InterruptedException) {
        when {
          running.get() -> {
            Thread.currentThread().interrupt()
            break
          }
        }
      }
    }
  }

  private fun drainBatch(): List<T> {
    val first = when {
      running.get() -> queue.poll(flushInterval.inWholeMilliseconds, TimeUnit.MILLISECONDS)
      else -> queue.poll()
    } ?: return emptyList()

    return buildList(batchSize) {
      add(first)
      queue.drainTo(this, batchSize - 1)
    }
  }

  private fun flushBatch(batch: List<T>) {
    runCatching {
      duckDbPool.withAppender(schema = schema, table = tableName) { appender ->
        batch.forEach { record ->
          appender.beginRow()
          appendRow(appender, record)
          appender.endRow()
        }
      }
    }.onSuccess {
      log.trace { "Flushed ${batch.size} record(s) to '$tableName'" }
    }.onFailure { ex ->
      log.error(ex) { "Failed to append ${batch.size} record(s) to '$tableName': ${ex.message}" }
    }
  }
}
