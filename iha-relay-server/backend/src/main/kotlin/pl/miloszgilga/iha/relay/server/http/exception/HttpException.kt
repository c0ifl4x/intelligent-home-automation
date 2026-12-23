package pl.miloszgilga.iha.relay.server.http.exception

import io.javalin.http.HttpResponseException
import io.javalin.http.HttpStatus

internal enum class ApiErrorCode {
  INVALID_CREDENTIALS,
  SESSION_INVALID,
  SESSION_NOT_FOUND,
  SESSION_CREATE_FAILED,
  SESSION_DESTROY_FAILED,
  FORBIDDEN,
  CONFLICT,
  INVALID_BODY,
  INTERNAL_ERROR,
  PASSWORD_MISMATCH,
  PASSWORD_TOO_WEAK,
  PASSWORD_CHANGE_FAILED,
  USER_ALREADY_EXISTS,
  ;
}

internal sealed class ApiHttpException(
  status: HttpStatus,
  val code: ApiErrorCode,
  details: Map<String, String> = emptyMap(),
) : HttpResponseException(
  status.code,
  code.name,
  details,
) {
  val httpStatus: HttpStatus = status
}

internal class BadRequestApiException(
  code: ApiErrorCode = ApiErrorCode.INVALID_BODY,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.BAD_REQUEST, code, details)

internal class UnauthorizedApiException(
  code: ApiErrorCode = ApiErrorCode.SESSION_INVALID,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.UNAUTHORIZED, code, details)

internal class ForbiddenApiException(
  code: ApiErrorCode = ApiErrorCode.FORBIDDEN,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.FORBIDDEN, code, details)

internal class NotFoundApiException(
  code: ApiErrorCode = ApiErrorCode.SESSION_NOT_FOUND,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.NOT_FOUND, code, details)

internal class ConflictApiException(
  code: ApiErrorCode = ApiErrorCode.CONFLICT,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.CONFLICT, code, details)

internal class InternalServerErrorApiException(
  code: ApiErrorCode = ApiErrorCode.INTERNAL_ERROR,
  details: Map<String, String> = emptyMap(),
) : ApiHttpException(HttpStatus.INTERNAL_SERVER_ERROR, code, details)
