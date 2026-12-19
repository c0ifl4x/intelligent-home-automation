package pl.miloszgilga.iha.relay.server.http

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.config.JavalinConfig
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.http.UnauthorizedResponse
import tools.jackson.core.exc.StreamReadException
import tools.jackson.databind.exc.MismatchedInputException

private val log = KotlinLogging.logger {}

internal data class ApiErrorResponse(
  val status: Int,
  val error: String,
  val message: String,
)

internal abstract class BaseExceptionHandler {
  protected fun respondJson(ctx: Context, status: HttpStatus, message: String?) {
    ctx.status(status)
    ctx.json(
      ApiErrorResponse(
        status = status.code,
        error = status.message,
        message = message ?: status.message,
      ),
    )
  }

  protected inline fun <reified T : Exception> registerHandler(
    config: JavalinConfig,
    crossinline resolve: (T, Context) -> Pair<HttpStatus, String?>,
  ) {
    config.routes.exception(T::class.java) { ex, ctx ->
      val (status, message) = resolve(ex, ctx)
      respondJson(ctx, status, message)
    }
  }
}

internal class HttpExceptionHandlers : BaseExceptionHandler() {
  fun register(config: JavalinConfig) {
    registerHandler<HttpApiException>(config) { ex, _ ->
      log.warn { "API pipeline error (${ex.status.code}): ${ex.message}" }
      ex.status to ex.message
    }
    registerHandler<UnauthorizedResponse>(config) { ex, ctx ->
      log.warn { "Unauthorized request to ${ctx.path()}: ${ex.message}" }
      HttpStatus.UNAUTHORIZED to ex.message
    }
    registerHandler<MismatchedInputException>(config) { ex, ctx ->
      val reason = ex.cause?.message
        ?: ex.originalMessage
        ?: "Invalid request payload"
      log.warn { "Malformed JSON body on ${ctx.method()} ${ctx.path()}: $reason" }
      HttpStatus.BAD_REQUEST to "Invalid request body"
    }
    registerHandler<StreamReadException>(config) { ex, ctx ->
      log.warn { "Malformed JSON syntax on ${ctx.method()} ${ctx.path()}: ${ex.originalMessage}" }
      HttpStatus.BAD_REQUEST to "Invalid request body"
    }
    registerHandler<Exception>(config) { ex, _ ->
      log.error(ex) { "An unexpected error occurred: ${ex.message}" }
      HttpStatus.INTERNAL_SERVER_ERROR to "Internal server error"
    }
  }
}
