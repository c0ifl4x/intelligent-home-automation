package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.http.SessionAuthenticator
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.InternalServerErrorApiException
import pl.miloszgilga.iha.relay.server.http.exception.NotFoundApiException
import pl.miloszgilga.iha.relay.server.http.exception.UnauthorizedApiException
import pl.miloszgilga.iha.relay.server.http.orThrow
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import pl.miloszgilga.iha.relay.server.security.hashPassword
import java.time.Instant
import java.util.UUID
import javax.security.auth.login.LoginException

private val log = KotlinLogging.logger {}

internal interface AuthService {
  fun login(username: String, password: String, ttlSeconds: Long): Pair<String, Boolean>

  fun logout(sessionId: String?)

  fun currentUser(headerToken: String?, cookieToken: String?, renewTtlSeconds: Long): UserDetails?

  fun passwordStatus(username: String): Boolean

  fun changePassword(
    username: String,
    currentPassword: String,
    newPassword: String,
    repeatNewPassword: String
  )

  fun keepPassword(userId: Long, doNotCheck: Boolean)
}

internal class AuthServiceImpl(
  private val passwordManager: PasswordManager,
  private val userRepository: UserRepository,
  private val sessionRepository: SessionRepository,
  private val authenticator: SessionAuthenticator,
) : AuthService {
  override fun login(username: String, password: String, ttlSeconds: Long): Pair<String, Boolean> {
    passwordManager.verify(username, password)
      .takeIf { it }
      .orThrow { UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS) }

    val userId = userRepository
      .getUserId(username)
      .orThrow { UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS) }

    val sessionToken = UUID.randomUUID().toString()
    val expiresAt = Instant.now().plusSeconds(ttlSeconds)

    sessionRepository.createSession(sessionToken, userId, expiresAt)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.SESSION_CREATE_FAILED) }

    // null if user not exists yet, impossible state here, user must exist
    val mustChangePassword = userRepository.userHasDefaultPassword(username) ?: false
    return sessionToken to mustChangePassword
  }

  override fun logout(sessionId: String?) {
    val validSessionId = sessionId.orThrow { NotFoundApiException(ApiErrorCode.SESSION_NOT_FOUND) }
    sessionRepository.destroySession(validSessionId)
      .takeIf { it }
      .orThrow { InternalServerErrorApiException(ApiErrorCode.SESSION_DESTROY_FAILED) }
  }

  override fun currentUser(headerToken: String?, cookieToken: String?, renewTtlSeconds: Long): UserDetails? =
    runCatching {
      authenticator.authenticate(
        headerToken = headerToken,
        cookieToken = cookieToken,
        renewTtlSeconds = renewTtlSeconds,
      )
    }.fold(
      onSuccess = { it.userDetails },
      onFailure = { ex ->
        when (ex) {
          is LoginException -> {
            log.debug { "No active authenticated session for currentUser check: ${ex.message}" }
            null
          }

          else -> throw ex
        }
      },
    )

  override fun passwordStatus(username: String): Boolean {
    if (!userRepository.userExists(username)) {
      log.warn { "Password status check rejected - user not found: '$username'" }
      throw UnauthorizedApiException(ApiErrorCode.SESSION_INVALID)
    }
    return userRepository.userHasDefaultPassword(username) ?: false
  }

  override fun changePassword(
    username: String,
    currentPassword: String,
    newPassword: String,
    repeatNewPassword: String
  ) {
    if (!passwordManager.verify(username, currentPassword)) {
      log.warn { "Password change rejected for '$username': incorrect current password" }
      throw UnauthorizedApiException(ApiErrorCode.INVALID_CREDENTIALS)
    }
    val hashedNewPassword = newPassword.hashPassword()
    val updated = userRepository.updateUserPassword(
      username = username,
      newHashedPassword = hashedNewPassword,
      defaultPassword = false,
    )
    if (!updated) {
      throw InternalServerErrorApiException(ApiErrorCode.PASSWORD_CHANGE_FAILED)
    }
    passwordManager.onPasswordChanged(username)
  }

  override fun keepPassword(userId: Long, doNotCheck: Boolean) {
    val updated = userRepository.setDoNotCheckPassword(userId, doNotCheck)
    if (!updated) {
      throw InternalServerErrorApiException(ApiErrorCode.PASSWORD_CHANGE_FAILED)
    }
  }
}
