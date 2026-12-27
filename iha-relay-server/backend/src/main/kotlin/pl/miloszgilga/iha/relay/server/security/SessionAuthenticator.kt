package pl.miloszgilga.iha.relay.server.security

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.orThrow
import java.time.Instant
import javax.security.auth.login.LoginException

private val log = KotlinLogging.logger {}

internal data class AuthenticatedSession(
  val sessionId: String,
  val userDetails: UserDetails,
  val permissions: List<String>,
)

internal interface Authenticator {
  fun authenticate(headerToken: String?, cookieToken: String?, renewTtlSeconds: Long? = null): AuthenticatedSession
}

internal class SessionAuthenticator<T>(
  private val sessionRepository: SessionRepository,
  private val permissionManager: PermissionManager<T>,
) : Authenticator where T : Enum<T>, T : BitmaskPermission {
  override fun authenticate(headerToken: String?, cookieToken: String?, renewTtlSeconds: Long?): AuthenticatedSession {
    val sessionToken = resolveToken(headerToken, cookieToken)
      .orThrow { LoginException("No session token found in headers or cookies") }

    val userDetails = sessionRepository.getSession(sessionToken)
      .orThrow { LoginException("Session does not exist or expired") }

    when {
      !userDetails.isActive -> throw LoginException("User account is inactive")
      renewTtlSeconds != null &&
        !sessionRepository.updateSessionTime(sessionToken, Instant.now().plusSeconds(renewTtlSeconds)) ->
        throw LoginException("Updating session time failed")
    }
    val permissions = permissionManager.getActivePermissionsAsStrings(userDetails.permissionsMask)
    log.debug {
      "Authentication successful for user: ${userDetails.username} (permissions: $permissions)"
    }
    return AuthenticatedSession(
      sessionId = sessionToken,
      userDetails = userDetails,
      permissions = permissions,
    )
  }
}

private fun resolveToken(headerToken: String?, cookieToken: String?): String? = when {
  !headerToken.isNullOrBlank() -> headerToken.also { log.debug { "Found session ID in headers: $it" } }
  !cookieToken.isNullOrBlank() -> cookieToken.also { log.debug { "Found session ID in cookie: $it" } }
  else -> null
}
