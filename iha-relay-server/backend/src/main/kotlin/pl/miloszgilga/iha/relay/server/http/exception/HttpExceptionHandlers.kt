package pl.miloszgilga.iha.relay.server.http.exception

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.config.JavalinConfig
import io.javalin.http.Context
import io.javalin.http.HttpResponseException
import io.javalin.http.HttpStatus
import tools.jackson.core.exc.StreamReadException
import tools.jackson.databind.exc.MismatchedInputException

private val log = KotlinLogging.logger {}

internal data class ApiErrorResponse(
  val status: Int,
  val error: String,
  val message: String,
  val details: Map<String, String>? = null,
)

private fun Throwable.findApiHttpException(): ApiHttpException? =
  generateSequence(this) { it.cause }
    .filterIsInstance<ApiHttpException>()
    .firstOrNull()

internal abstract class BaseExceptionHandler {
  protected fun respondJson(
    ctx: Context,
    status: HttpStatus,
    code: ApiErrorCode,
    details: Map<String, String> = emptyMap(),
  ) {
    ctx.status(status)
    ctx.json(
      ApiErrorResponse(
        status = status.code,
        error = status.message,
        message = code.name,
        details = details.takeIf { it.isNotEmpty() },
      ),
    )
  }

  protected inline fun <reified T : Exception> registerHandler(
    config: JavalinConfig,
    crossinline resolve: (T, Context) -> ApiHttpException,
  ) {
    config.routes.exception(T::class.java) { ex, ctx ->
      val mapped = resolve(ex, ctx)
      respondJson(ctx, mapped.httpStatus, mapped.code, mapped.details)
    }
  }
}

internal class GenericApiHttpException(
  status: HttpStatus,
  code: ApiErrorCode,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(status, code, details)

internal class HttpExceptionHandlers : BaseExceptionHandler() {
  fun register(config: JavalinConfig) {
    registerHandler<ApiHttpException>(config) { ex, ctx ->
      logUnwrappedApiException(ex, ctx)
      ex
    }
    registerHandler<HttpResponseException>(config) { ex, ctx ->
      ex.findApiHttpException()?.let { apiEx ->
        logUnwrappedApiException(apiEx, ctx)
        return@registerHandler apiEx
      }
      val status = HttpStatus.entries.firstOrNull { it.code == ex.status } ?: HttpStatus.INTERNAL_SERVER_ERROR
      val code = if (status == HttpStatus.INTERNAL_SERVER_ERROR) {
        ApiErrorCode.INTERNAL_ERROR
      } else {
        ApiErrorCode.FORBIDDEN
      }
      log.warn {
        "Unhandled Javalin HttpResponseException (${ex.status}) on ${ctx.method()} ${ctx.path()}: " +
          "${ex.message}, details=${ex.details}"
      }
      GenericApiHttpException(status, code, ex.details)
    }
    registerHandler<MismatchedInputException>(config) { ex, ctx ->
      ex.findApiHttpException()?.let { apiEx ->
        logUnwrappedApiException(apiEx, ctx)
        return@registerHandler apiEx
      }
      val reason = ex.cause?.message ?: ex.originalMessage ?: "Invalid request payload"
      log.warn { "Malformed JSON body on ${ctx.method()} ${ctx.path()}: $reason" }
      BadRequestApiException(ApiErrorCode.INVALID_BODY)
    }
    registerHandler<StreamReadException>(config) { ex, ctx ->
      ex.findApiHttpException()?.let { apiEx ->
        logUnwrappedApiException(apiEx, ctx)
        return@registerHandler apiEx
      }
      log.warn { "Malformed JSON syntax on ${ctx.method()} ${ctx.path()}: ${ex.originalMessage}" }
      BadRequestApiException(ApiErrorCode.INVALID_BODY)
    }
    registerHandler<Exception>(config) { ex, ctx ->
      ex.findApiHttpException()?.let { apiEx ->
        logUnwrappedApiException(apiEx, ctx)
        return@registerHandler apiEx
      }
      log.error(ex) { "An unexpected error occurred on ${ctx.method()} ${ctx.path()}: ${ex.message}" }
      InternalServerErrorApiException(ApiErrorCode.INTERNAL_ERROR)
    }
  }

  private fun logUnwrappedApiException(ex: ApiHttpException, ctx: Context) {
    log.warn {
      "API error (${ex.httpStatus.code}/${ex.code.name}) on ${ctx.method()} ${ctx.path()}, " +
        "details=${ex.details}"
    }
  }
}
