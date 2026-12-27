package pl.miloszgilga.iha.relay.server.http.exception

import pl.miloszgilga.iha.relay.server.service.AccountInactiveException
import pl.miloszgilga.iha.relay.server.service.ForbiddenUserActionException
import pl.miloszgilga.iha.relay.server.service.InsufficientPermissionsException
import pl.miloszgilga.iha.relay.server.service.InvalidActivationTokenException
import pl.miloszgilga.iha.relay.server.service.InvalidCredentialsException
import pl.miloszgilga.iha.relay.server.service.PasswordChangeFailedException
import pl.miloszgilga.iha.relay.server.service.PasswordMismatchException
import pl.miloszgilga.iha.relay.server.service.ServiceException
import pl.miloszgilga.iha.relay.server.service.ServiceOperationException
import pl.miloszgilga.iha.relay.server.service.SessionInvalidException
import pl.miloszgilga.iha.relay.server.service.SessionNotFoundException
import pl.miloszgilga.iha.relay.server.service.SessionOperationException
import pl.miloszgilga.iha.relay.server.service.UserAlreadyExistsException
import pl.miloszgilga.iha.relay.server.service.UserNotFoundException

internal inline fun <T> runService(block: () -> T): T = try {
  block()
} catch (ex: ServiceException) {
  throw ex.toApiHttpException()
}

internal fun ServiceException.toApiHttpException(): ApiHttpException = when (this) {
  is UserAlreadyExistsException -> ConflictApiException(ApiErrorCode.USER_ALREADY_EXISTS, details)
  is UserNotFoundException -> NotFoundApiException(ApiErrorCode.INVALID_BODY, details)
  is ForbiddenUserActionException -> ForbiddenApiException(ApiErrorCode.FORBIDDEN, details)
  is InvalidCredentialsException -> UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS, details)
  is InvalidActivationTokenException -> UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS, details)
  is SessionInvalidException -> UnauthorizedApiException(ApiErrorCode.SESSION_INVALID, details)
  is SessionNotFoundException -> NotFoundApiException(ApiErrorCode.SESSION_NOT_FOUND, details)
  is AccountInactiveException -> ForbiddenApiException(ApiErrorCode.FORBIDDEN, details)
  is PasswordMismatchException -> BadRequestApiException(ApiErrorCode.PASSWORD_MISMATCH, details)
  is PasswordChangeFailedException -> InternalServerErrorApiException(ApiErrorCode.PASSWORD_CHANGE_FAILED, details)
  is SessionOperationException -> when (reason) {
    "session_create_failed" -> InternalServerErrorApiException(ApiErrorCode.SESSION_CREATE_FAILED, details)
    "session_destroy_failed" -> InternalServerErrorApiException(ApiErrorCode.SESSION_DESTROY_FAILED, details)
    else -> InternalServerErrorApiException(ApiErrorCode.INTERNAL_ERROR, details)
  }

  is ServiceOperationException -> InternalServerErrorApiException(ApiErrorCode.INTERNAL_ERROR, details)
  is InsufficientPermissionsException -> ForbiddenApiException(ApiErrorCode.FORBIDDEN, details)
}
