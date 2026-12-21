package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.get
import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.ApiBuilder.post
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.http.bodyAsClass
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.ATTR_SESSION_ID
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_COOKIE_NAME
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.Validatable
import pl.miloszgilga.iha.relay.server.http.clearSessionCookie
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.protectedDelete
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.http.protectedPost
import pl.miloszgilga.iha.relay.server.http.requireAuthenticatedUser
import pl.miloszgilga.iha.relay.server.http.setSessionCookie
import pl.miloszgilga.iha.relay.server.http.validate
import pl.miloszgilga.iha.relay.server.service.AuthService

private val PASSWORD_REGEX = Regex("""^(?=.*[a-z])(?=.*[A-Z])(?=.*\d).{8,40}$""")

internal data class LoginRequest(
  val username: String?,
  val password: String?,
) : Validatable {
  override fun validate() {
    validate {
      rule(
        selector = { it.username },
        code = ApiErrorCode.INVALID_CREDENTIALS,
        details = mapOf("field" to "username"),
        predicate = { !it.isNullOrBlank() },
      )
      rule(
        selector = { it.password },
        code = ApiErrorCode.INVALID_CREDENTIALS,
        details = mapOf("field" to "password"),
        predicate = { !it.isNullOrBlank() },
      )
    }
  }
}

internal data class LoginResponse(
  val headerName: String,
  val sessionId: String,
  val mustChangePassword: Boolean,
)

internal data class SessionUserDto(
  val id: Long,
  val username: String,
  val isActive: Boolean,
  val permissionsMask: Long,
  val isSystemAccount: Boolean,
)

internal data class CurrentUserResponse(
  val authenticated: Boolean,
  val user: SessionUserDto?,
)

internal data class ChangePasswordRequest(
  val currentPassword: String?,
  val newPassword: String?,
  val repeatNewPassword: String?,
) : Validatable {
  override fun validate() {
    validate {
      rule(
        selector = { it.currentPassword },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "currentPassword"),
        predicate = { !it.isNullOrBlank() },
      )
      rule(
        selector = { it.newPassword },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "newPassword"),
        predicate = { !it.isNullOrBlank() },
      )
      rule(
        selector = { it.repeatNewPassword },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "repeatNewPassword"),
        predicate = { it != null },
      )
      rule(
        selector = { it.newPassword },
        code = ApiErrorCode.PASSWORD_TOO_WEAK,
        details = mapOf("field" to "newPassword", "minLength" to "8", "maxLength" to "40"),
        predicate = { it != null && PASSWORD_REGEX.matches(it) },
      )
      crossRule(
        code = ApiErrorCode.PASSWORD_MISMATCH,
        details = mapOf("field" to "repeatNewPassword"),
        predicate = { it.newPassword == it.repeatNewPassword },
      )
      crossRule(
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "newPassword", "reason" to "same_as_current"),
        predicate = { it.newPassword != it.currentPassword },
      )
    }
  }
}

internal data class KeepPasswordRequest(
  val doNotCheck: Boolean = false,
)

internal data class PasswordPolicyStatusResponse(
  val mustChangePassword: Boolean,
)

internal class AuthRoutes(
  private val authService: AuthService,
  private val sessionAuth: HttpSessionAuth,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    path("/api/v1/auth") {
      post("/login", ::login)
      get("/me", ::me)
      protectedDelete("/logout", sessionAuth, handler = ::logout)
      path("/password") {
        protectedGet("/status", sessionAuth, handler = ::passwordStatus)
        protectedPost("", sessionAuth, handler = ::changePassword)
        protectedPost("/keep", sessionAuth, handler = ::keepPassword)
      }
    }
  }

  private fun login(ctx: Context) {
    val request = ctx.bodyAsClass<LoginRequest>()
    val (sessionToken, mustChangePassword) = authService.login(
      username = requireNotNull(request.username),
      password = requireNotNull(request.password),
      ttlSeconds = sessionAuth.sessionTtl,
    )
    ctx.setSessionCookie(sessionToken, sessionAuth.sessionTtlSec)
    ctx.status(HttpStatus.OK)
    ctx.json(
      LoginResponse(
        headerName = SID_HEADER_NAME,
        sessionId = sessionToken,
        mustChangePassword = mustChangePassword,
      ),
    )
  }

  private fun me(ctx: Context) {
    val user = authService.currentUser(
      headerToken = ctx.header(SID_HEADER_NAME),
      cookieToken = ctx.cookie(SID_COOKIE_NAME),
      renewTtlSeconds = sessionAuth.sessionTtl,
    )
    ctx.status(HttpStatus.OK)
    ctx.json(
      CurrentUserResponse(
        authenticated = user != null,
        user = user?.toDto(),
      ),
    )
  }

  private fun logout(ctx: Context) {
    val sessionId = ctx.attribute<String>(ATTR_SESSION_ID)
    authService.logout(sessionId)
    ctx.clearSessionCookie()
    ctx.status(HttpStatus.NO_CONTENT)
  }

  private fun passwordStatus(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    ctx.status(HttpStatus.OK)
    ctx.json(
      PasswordPolicyStatusResponse(
        mustChangePassword = authService.passwordStatus(user.username),
      )
    )
  }

  private fun changePassword(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<ChangePasswordRequest>()
    authService.changePassword(
      username = user.username,
      currentPassword = requireNotNull(request.currentPassword),
      newPassword = requireNotNull(request.newPassword),
      repeatNewPassword = requireNotNull(request.repeatNewPassword),
    )
    ctx.status(HttpStatus.NO_CONTENT)
  }

  private fun keepPassword(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<KeepPasswordRequest>()
    authService.keepPassword(user.id, request.doNotCheck)
    ctx.status(HttpStatus.NO_CONTENT)
  }
}

private fun UserDetails.toDto(): SessionUserDto = SessionUserDto(
  id = id,
  username = username,
  isActive = isActive,
  permissionsMask = permissionsMask,
  isSystemAccount = isSystemAccount,
)
