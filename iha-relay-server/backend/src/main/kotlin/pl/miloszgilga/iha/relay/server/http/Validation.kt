package pl.miloszgilga.iha.relay.server.http

import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.BadRequestApiException

internal fun interface Validatable {
  fun validate()
}

internal data class ValidationViolation(
  val code: ApiErrorCode,
  val details: Map<String, String> = emptyMap(),
)

internal class RequestValidator<T : Any>(
  private val target: T,
) {
  private val violations = mutableListOf<ValidationViolation>()

  fun <V> rule(
    selector: (T) -> V,
    code: ApiErrorCode,
    details: Map<String, String> = emptyMap(),
    predicate: (V) -> Boolean,
  ): RequestValidator<T> = apply {
    if (!predicate(selector(target))) {
      violations += ValidationViolation(code = code, details = details)
    }
  }

  fun crossRule(
    code: ApiErrorCode,
    details: Map<String, String> = emptyMap(),
    predicate: (T) -> Boolean,
  ): RequestValidator<T> = apply {
    if (!predicate(target)) {
      violations += ValidationViolation(code = code, details = details)
    }
  }

  fun validateOrThrow() {
    val first = violations.firstOrNull() ?: return
    throw BadRequestApiException(
      code = first.code,
      details = first.details,
    )
  }
}

internal fun <T : Any> T.validate(block: RequestValidator<T>.() -> Unit) {
  RequestValidator(this).apply(block).validateOrThrow()
}
