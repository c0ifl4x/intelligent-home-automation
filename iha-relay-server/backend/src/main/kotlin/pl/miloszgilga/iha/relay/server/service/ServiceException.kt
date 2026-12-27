package pl.miloszgilga.iha.relay.server.service

internal sealed class ServiceException(
  val reason: String,
  val details: Map<String, String> = emptyMap(),
) : RuntimeException(reason)

internal class UserAlreadyExistsException(
  val username: String,
) : ServiceException(
  reason = "user_already_exists",
  details = mapOf("field" to "username", "reason" to "already_exists"),
)

internal class UserNotFoundException(
  val userId: Long,
) : ServiceException(
  reason = "user_not_found",
  details = mapOf("field" to "userId", "reason" to "user_not_found"),
)

internal class ForbiddenUserActionException(
  val action: String,
  reason: String,
) : ServiceException(
  reason = reason,
  details = mapOf("reason" to reason, "action" to action),
)

internal class ServiceOperationException(
  reason: String,
  details: Map<String, String> = emptyMap(),
) : ServiceException(reason = reason, details = details)

internal class InvalidCredentialsException : ServiceException(
  reason = "invalid_credentials",
  details = mapOf("reason" to "invalid_credentials"),
)

internal class AccountInactiveException : ServiceException(
  reason = "account_inactive",
  details = mapOf("reason" to "account_inactive"),
)

internal class InvalidActivationTokenException : ServiceException(
  reason = "invalid_activation_token",
  details = mapOf("reason" to "invalid_activation_token"),
)

internal class SessionInvalidException : ServiceException(
  reason = "session_invalid",
  details = mapOf("reason" to "session_invalid"),
)

internal class SessionNotFoundException : ServiceException(
  reason = "session_not_found",
  details = mapOf("reason" to "session_not_found"),
)

internal class SessionOperationException(
  reason: String,
) : ServiceException(
  reason = reason,
  details = mapOf("reason" to reason),
)

internal class PasswordMismatchException : ServiceException(
  reason = "password_mismatch",
  details = mapOf("field" to "repeatNewPassword", "reason" to "password_mismatch"),
)

internal class PasswordChangeFailedException(
  reason: String = "password_change_failed",
) : ServiceException(
  reason = reason,
  details = mapOf("reason" to reason),
)

internal class InsufficientPermissionsException(
  reason: String = "insufficient_permissions",
) : ServiceException(
  reason = reason,
  details = mapOf("reason" to reason),
)
