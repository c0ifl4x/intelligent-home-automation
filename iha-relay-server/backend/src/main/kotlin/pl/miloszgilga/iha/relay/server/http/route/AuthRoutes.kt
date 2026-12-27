package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.get
import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.ApiBuilder.post
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.http.bodyAsClass
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse
import io.javalin.openapi.OpenApiSecurity
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.AuthClientKind
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.ProtectedRoutePattern
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_COOKIE_NAME
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.Validatable
import pl.miloszgilga.iha.relay.server.http.applyNoStoreHeaders
import pl.miloszgilga.iha.relay.server.http.clearSessionCookie
import pl.miloszgilga.iha.relay.server.http.clientKindOrNull
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.runService
import pl.miloszgilga.iha.relay.server.http.protectedDelete
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.http.protectedPost
import pl.miloszgilga.iha.relay.server.http.requireAuthenticatedUser
import pl.miloszgilga.iha.relay.server.http.resolveAccessContractOf
import pl.miloszgilga.iha.relay.server.http.sessionId
import pl.miloszgilga.iha.relay.server.http.setSessionCookie
import pl.miloszgilga.iha.relay.server.http.validate
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import pl.miloszgilga.iha.relay.server.security.ResourceAccessDto
import pl.miloszgilga.iha.relay.server.security.UserValidationRules.PASSWORD_MAX
import pl.miloszgilga.iha.relay.server.security.UserValidationRules.PASSWORD_MIN
import pl.miloszgilga.iha.relay.server.security.isValidPassword
import pl.miloszgilga.iha.relay.server.security.permissionExpr
import pl.miloszgilga.iha.relay.server.service.AuthService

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
  val isAdmin: Boolean = false,
  val panelAccess: Boolean = false,
  val user: SessionUserDto?,
  val permissions: List<String> = emptyList(),
  val access: Map<String, ResourceAccessDto> = emptyMap(),
  val allowedPatterns: List<String> = emptyList(),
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
        details = mapOf(
          "field" to "newPassword",
          "minLength" to PASSWORD_MIN.toString(),
          "maxLength" to PASSWORD_MAX.toString(),
        ),
        predicate = { it != null && it.isValidPassword() },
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

internal data class ActivateAccountRequest(
  val token: String?,
  val newPassword: String?,
  val repeatNewPassword: String?,
) : Validatable {
  override fun validate() {
    validate {
      rule(
        selector = { it.token },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "token"),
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
        details = mapOf(
          "field" to "newPassword",
          "minLength" to PASSWORD_MIN.toString(),
          "maxLength" to PASSWORD_MAX.toString(),
        ),
        predicate = { it != null && it.isValidPassword() },
      )
      crossRule(
        code = ApiErrorCode.PASSWORD_MISMATCH,
        details = mapOf("field" to "repeatNewPassword"),
        predicate = { it.newPassword == it.repeatNewPassword },
      )
    }
  }
}

internal class AuthRoutes(
  private val authService: AuthService,
  private val permissionManager: PermissionManager<Permission>,
  private val sessionAuth: HttpSessionAuth,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    path("/api/v1/auth") {
      post("/login", ::login)
      get("/me", ::me)
      protectedDelete("/logout", sessionAuth, handler = ::logout)
      post("/activate", ::activateAccount)
      path("/password") {
        protectedGet("/status", sessionAuth, handler = ::passwordStatus)
        protectedPost(auth = sessionAuth, handler = ::changePassword)
        protectedPost("/keep", sessionAuth, handler = ::keepPassword)
      }
    }
  }

  @OpenApi(
    path = "/api/v1/auth/login",
    methods = [HttpMethod.POST],
    summary = "Log in with credentials",
    tags = ["Auth"],
    security = [],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = LoginRequest::class)],
    ),
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = LoginResponse::class)]),
      OpenApiResponse("400", description = "Invalid request body"),
      OpenApiResponse("401", description = "Invalid credentials"),
    ],
  )
  private fun login(ctx: Context) {
    val request = ctx.bodyAsClass<LoginRequest>().also { it.validate() }
    val kind = ctx.clientKindOrNull()
    val requiredExpression = if (kind == AuthClientKind.RELAY_PANEL) {
      permissionExpr(Permission.RELAY_PANEL_ACCESS)
    } else {
      null
    }
    val (sessionToken, mustChangePassword) = runService {
      authService.login(
        username = requireNotNull(request.username).trim(),
        password = requireNotNull(request.password),
        requiredExpression = requiredExpression,
        ttlSeconds = sessionAuth.sessionTtlSec,
        userAgent = ctx.userAgent(),
      )
    }
    ctx.setSessionCookie(sessionToken, sessionAuth.sessionTtlSecAsInt)
    ctx.status(HttpStatus.OK)
    ctx.json(
      LoginResponse(
        headerName = SID_HEADER_NAME,
        sessionId = sessionToken,
        mustChangePassword = mustChangePassword,
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/auth/me",
    methods = [HttpMethod.GET],
    summary = "Get current session user",
    tags = ["Auth"],
    security = [],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = CurrentUserResponse::class)]),
    ],
  )
  private fun me(ctx: Context) {
    val user = runService {
      authService.currentUser(
        headerToken = ctx.header(SID_HEADER_NAME),
        cookieToken = ctx.cookie(SID_COOKIE_NAME),
        renewTtlSeconds = sessionAuth.sessionTtlSec,
      )
    }
    val accessContract = resolveAccessContractOf<ProtectedRoutePattern, Permission>(user, permissionManager)
    ctx.status(HttpStatus.OK)
    ctx.json(
      CurrentUserResponse(
        authenticated = user != null,
        isAdmin = accessContract.isAdmin,
        panelAccess = user != null && permissionManager.matches(
          user.permissionsMask,
          permissionExpr(Permission.RELAY_PANEL_ACCESS),
        ),
        user = user?.toDto(),
        permissions = accessContract.permissions,
        access = accessContract.access,
        allowedPatterns = accessContract.allowedPatterns,
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/auth/logout",
    methods = [HttpMethod.DELETE],
    summary = "Log out current session",
    tags = ["Auth"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("204", description = "Session destroyed"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("404", description = "Session not found"),
    ],
  )
  private fun logout(ctx: Context) {
    val sessionId = ctx.sessionId()
    runService { authService.logout(sessionId) }
    ctx.clearSessionCookie()
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/auth/activate",
    methods = [HttpMethod.POST],
    summary = "Activate account and set initial password",
    tags = ["Auth"],
    security = [],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = ActivateAccountRequest::class)],
    ),
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = LoginResponse::class)]),
      OpenApiResponse("400", description = "Validation error"),
      OpenApiResponse("401", description = "Invalid, expired, or already used token"),
      OpenApiResponse("403", description = "Account inactive"),
    ],
  )
  private fun activateAccount(ctx: Context) {
    val request = ctx.bodyAsClass<ActivateAccountRequest>().also { it.validate() }
    ctx.applyNoStoreHeaders()
    val (sessionToken, mustChangePassword) = runService {
      authService.activateAccount(
        token = requireNotNull(request.token).trim(),
        newPassword = requireNotNull(request.newPassword),
        repeatNewPassword = requireNotNull(request.repeatNewPassword),
        sessionTtlSeconds = sessionAuth.sessionTtlSec,
        userAgent = ctx.userAgent()
      )
    }
    ctx.setSessionCookie(sessionToken, sessionAuth.sessionTtlSecAsInt)
    ctx.status(HttpStatus.OK)
    ctx.json(
      LoginResponse(
        headerName = SID_HEADER_NAME,
        sessionId = sessionToken,
        mustChangePassword = mustChangePassword,
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/auth/password/status",
    methods = [HttpMethod.GET],
    summary = "Get password policy status",
    tags = ["Auth"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = PasswordPolicyStatusResponse::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun passwordStatus(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val mustChangePassword = runService { authService.passwordStatus(user.username) }
    ctx.status(HttpStatus.OK)
    ctx.json(PasswordPolicyStatusResponse(mustChangePassword = mustChangePassword))
  }

  @OpenApi(
    path = "/api/v1/auth/password",
    methods = [HttpMethod.POST],
    summary = "Change current user password",
    tags = ["Auth"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = ChangePasswordRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "Password updated"),
      OpenApiResponse("400", description = "Validation error"),
      OpenApiResponse("401", description = "Unauthorized or invalid current password"),
    ],
  )
  private fun changePassword(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<ChangePasswordRequest>().also { it.validate() }
    runService {
      authService.changePassword(
        username = user.username,
        currentPassword = requireNotNull(request.currentPassword),
        newPassword = requireNotNull(request.newPassword),
        repeatNewPassword = requireNotNull(request.repeatNewPassword),
      )
    }
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/auth/password/keep",
    methods = [HttpMethod.POST],
    summary = "Update password check preference",
    tags = ["Auth"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = KeepPasswordRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "Preference saved"),
      OpenApiResponse("400", description = "Invalid request body"),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun keepPassword(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<KeepPasswordRequest>()
    runService { authService.keepPassword(user.id, request.doNotCheck) }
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
