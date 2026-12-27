package pl.miloszgilga.iha.relay.server.http

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.http.Context
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.ForbiddenApiException
import pl.miloszgilga.iha.relay.server.http.exception.UnauthorizedApiException
import pl.miloszgilga.iha.relay.server.orThrow
import pl.miloszgilga.iha.relay.server.security.Authenticator
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionExpression
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import javax.security.auth.login.LoginException

private val log = KotlinLogging.logger {}

private const val ATTR_SESSION_ID = "http.session.id"
private const val ATTR_AUTH_USER = "http.authenticated.user"
private const val ATTR_USER_PERMISSIONS = "http.authenticated.permissions"

internal class HttpSessionAuth(
  private val authenticator: Authenticator,
  private val permissionManager: PermissionManager<Permission>,
  val sessionTtlSec: Long,
) {
  val sessionTtlSecAsInt: Int
    get() = sessionTtlSec.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

  fun authenticate(ctx: Context): UserDetails {
    val auth = authenticator.authenticate(
      headerToken = ctx.header(SID_HEADER_NAME),
      cookieToken = ctx.cookie(SID_COOKIE_NAME),
      renewTtlSeconds = sessionTtlSec,
    )
    ctx.setSessionCookie(auth.sessionId, sessionTtlSecAsInt)
    ctx.attribute(ATTR_SESSION_ID, auth.sessionId)
    ctx.attribute(ATTR_AUTH_USER, auth.userDetails)
    ctx.attribute(ATTR_USER_PERMISSIONS, auth.permissions)
    return auth.userDetails
  }

  fun requireAuthenticated(ctx: Context): UserDetails = runCatching { authenticate(ctx) }
    .getOrElse { ex ->
      when (ex) {
        is LoginException -> {
          log.warn { "Authentication failed: ${ex.message}" }
          throw UnauthorizedApiException(ApiErrorCode.SESSION_INVALID)
        }

        else -> throw ex
      }
    }

  fun requireExpression(ctx: Context, expression: PermissionExpression) {
    val userDetails = requireAuthenticated(ctx)
    when (permissionManager.matches(userDetails.permissionsMask, expression)) {
      true -> log.debug {
        "Access GRANTED, user: ${userDetails.username} satisfied expression: $expression"
      }

      false -> {
        log.warn {
          "Access DENIED, user: ${userDetails.username} did not satisfy expression: $expression " +
            "(current mask: ${userDetails.permissionsMask})"
        }
        throw ForbiddenApiException(
          code = ApiErrorCode.FORBIDDEN,
          details = mapOf("requiredExpression" to expression.toString()),
        )
      }
    }
  }
}

internal fun Context.requireAuthenticatedUser(): UserDetails =
  attribute<UserDetails>(ATTR_AUTH_USER).orThrow { UnauthorizedApiException(ApiErrorCode.SESSION_INVALID) }

internal fun Context.sessionId(): String =
  attribute<String>(ATTR_SESSION_ID).orThrow { throw UnauthorizedApiException(ApiErrorCode.SESSION_INVALID) }
