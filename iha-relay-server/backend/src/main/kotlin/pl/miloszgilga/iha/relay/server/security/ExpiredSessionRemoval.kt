package pl.miloszgilga.iha.relay.server.security

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val log = KotlinLogging.logger {}

internal class ExpiredSessionRemoval(
  private val sessionRepository: SessionRepository,
  private val interval: Duration = 5.minutes,
  private val shutdownTimeout: Duration = 5.seconds,
) : ComponentLifecycle {

  private val running = AtomicBoolean(false)
  private var cleanupThread: Thread? = null

  override fun init() {
    if (!running.compareAndSet(false, true)) {
      return
    }
    cleanupThread = thread(
      isDaemon = true,
      name = "expired-session-cleanup",
    ) {
      cleanupLoop()
    }
    log.info { "Started expired session removal thread (interval=$interval)" }
  }

  override fun close() {
    if (!running.compareAndSet(true, false)) {
      return
    }
    log.info { "Shutting down expired session removal thread..." }
    cleanupThread?.apply {
      interrupt()
      join(shutdownTimeout.inWholeMilliseconds)
      if (isAlive) {
        log.warn { "Expired session thread did not terminate within $shutdownTimeout" }
      }
    }
    cleanupThread = null
  }

  private fun cleanupLoop() {
    while (running.get()) {
      sessionRepository.removeExpired()
      try {
        Thread.sleep(interval.inWholeMilliseconds)
      } catch (_: InterruptedException) {
        when {
          running.get() -> Thread.currentThread().interrupt()
        }
        break
      }
    }
  }
}

internal fun defaultCleanupInterval(sessionTtl: Duration): Duration {
  val candidate = sessionTtl / 4
  return candidate.coerceIn(10.seconds, 15.minutes)
}
