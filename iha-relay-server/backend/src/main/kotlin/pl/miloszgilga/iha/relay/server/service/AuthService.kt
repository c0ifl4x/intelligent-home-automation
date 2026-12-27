package pl.miloszgilga.iha.relay.server.service

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.TransactionRunner
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.security.Authenticator
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import pl.miloszgilga.iha.relay.server.security.PermissionExpression
import pl.miloszgilga.iha.relay.server.security.PermissionMatcher
import pl.miloszgilga.iha.relay.server.security.hashActivationToken
import pl.miloszgilga.iha.relay.server.security.hashPassword
import java.time.Instant
import java.util.UUID
import javax.security.auth.login.LoginException

private val log = KotlinLogging.logger {}

internal interface AuthService {
  fun login(
    username: String,
    password: String,
    requiredExpression: PermissionExpression? = null,
    ttlSeconds: Long,
    userAgent: String? = null,
  ): Pair<String, Boolean>

  fun logout(sessionId: String?)

  fun currentUser(headerToken: String?, cookieToken: String?, renewTtlSeconds: Long): UserDetails?

  fun passwordStatus(username: String): Boolean

  fun changePassword(
    username: String,
    currentPassword: String,
    newPassword: String,
    repeatNewPassword: String,
  )

  fun keepPassword(userId: Long, doNotCheck: Boolean)

  fun activateAccount(
    token: String,
    newPassword: String,
    repeatNewPassword: String,
    sessionTtlSeconds: Long,
    userAgent: String? = null,
  ): Pair<String, Boolean>
}

internal class AuthServiceImpl(
  private val passwordManager: PasswordManager,
  private val permissionMatcher: PermissionMatcher,
  private val userRepository: UserRepository,
  private val sessionRepository: SessionRepository,
  private val activationTokenRepository: ActivationTokenRepository,
  private val authenticator: Authenticator,
  private val transactionRunner: TransactionRunner,
) : AuthService {

  override fun login(
    username: String,
    password: String,
    requiredExpression: PermissionExpression?,
    ttlSeconds: Long,
    userAgent: String?,
  ): Pair<String, Boolean> {
    val user = requireActiveUser(username) { throw InvalidCredentialsException() }
    if (!passwordManager.verify(username, password)) {
      throw InvalidCredentialsException()
    }
    if (requiredExpression != null && !permissionMatcher.matches(user.permissionsMask, requiredExpression)) {
      throw InsufficientPermissionsException()
    }
    val sessionToken =
      openSession(userId = user.id, now = Instant.now(), ttlSeconds = ttlSeconds, userAgent = userAgent)
    val mustChangePassword = userRepository.mustChangePassword(username) ?: false
    return sessionToken to mustChangePassword
  }

  override fun logout(sessionId: String?) {
    val validSessionId = sessionId?.takeIf { it.isNotBlank() } ?: throw SessionNotFoundException()
    if (!sessionRepository.destroySession(validSessionId)) {
      throw SessionOperationException(reason = "session_destroy_failed")
    }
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

  override fun passwordStatus(username: String): Boolean = userRepository.mustChangePassword(username)
    ?: run {
      log.warn { "Password status check rejected - user not found: $username" }
      throw SessionInvalidException()
    }

  override fun changePassword(
    username: String,
    currentPassword: String,
    newPassword: String,
    repeatNewPassword: String,
  ) {
    ensurePasswordsMatch(newPassword, repeatNewPassword)
    if (!passwordManager.verify(username, currentPassword)) {
      log.warn { "Password change rejected for '$username': incorrect current password" }
      throw InvalidCredentialsException()
    }
    val updated = userRepository.updateUserPassword(
      username = username,
      newHashedPassword = newPassword.hashPassword(),
      defaultPassword = false,
    )
    if (!updated) {
      throw PasswordChangeFailedException()
    }
    passwordManager.onPasswordChanged(username)
  }

  override fun keepPassword(userId: Long, doNotCheck: Boolean) {
    val updated = userRepository.setDoNotCheckPassword(userId, doNotCheck)
    if (!updated) {
      throw PasswordChangeFailedException(reason = "password_policy_update_failed")
    }
  }

  override fun activateAccount(
    token: String,
    newPassword: String,
    repeatNewPassword: String,
    sessionTtlSeconds: Long,
    userAgent: String?,
  ): Pair<String, Boolean> {
    ensurePasswordsMatch(newPassword, repeatNewPassword)
    val now = Instant.now()
    val record = activationTokenRepository.findValidToken(hashActivationToken(token), now.toEpochMilli())
      ?: throw InvalidActivationTokenException()

    val user = requireActiveUser(record.userId) { throw InvalidActivationTokenException() }
    val hashedPassword = newPassword.hashPassword()

    val sessionToken = transactionRunner.inTransaction {
      if (!activationTokenRepository.consumeToken(record.id, now.toEpochMilli())) {
        throw InvalidActivationTokenException()
      }
      val updated = userRepository.updateUserPasswordById(
        userId = user.id,
        newHashedPassword = hashedPassword,
        defaultPassword = false,
      )
      if (!updated) {
        throw PasswordChangeFailedException()
      }
      openSession(userId = user.id, now = now, ttlSeconds = sessionTtlSeconds, userAgent = userAgent)
    }

    passwordManager.onPasswordChanged(user.username)
    return sessionToken to false
  }

  private fun ensurePasswordsMatch(newPassword: String, repeatNewPassword: String) {
    if (newPassword != repeatNewPassword) {
      throw PasswordMismatchException()
    }
  }

  private inline fun requireActiveUser(lookup: () -> UserDetails?, onMissing: () -> Nothing): UserDetails {
    val user = lookup() ?: onMissing()
    if (!user.isActive) {
      throw AccountInactiveException()
    }
    return user
  }

  private fun requireActiveUser(username: String, onMissing: () -> Nothing): UserDetails =
    requireActiveUser({ userRepository.getUserDetails(username) }, onMissing)

  private fun requireActiveUser(userId: Long, onMissing: () -> Nothing): UserDetails =
    requireActiveUser({ userRepository.getUserDetails(userId) }, onMissing)

  private fun openSession(userId: Long, now: Instant, ttlSeconds: Long, userAgent: String?): String {
    val sessionToken = UUID.randomUUID().toString()
    val expiresAt = now.plusSeconds(ttlSeconds)
    if (
      !sessionRepository.createSession(
        sessionId = sessionToken,
        userId = userId,
        createdAt = now,
        expiresAt = expiresAt,
        userAgent = userAgent,
      )
    ) {
      throw SessionOperationException(reason = "session_create_failed")
    }
    return sessionToken
  }
}
