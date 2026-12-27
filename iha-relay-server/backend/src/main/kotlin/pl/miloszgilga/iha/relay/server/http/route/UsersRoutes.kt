package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.http.bodyAsClass
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiRequestBody
import io.javalin.openapi.OpenApiResponse
import io.javalin.openapi.OpenApiSecurity
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.Validatable
import pl.miloszgilga.iha.relay.server.http.applyNoStoreHeaders
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.BadRequestApiException
import pl.miloszgilga.iha.relay.server.http.exception.runService
import pl.miloszgilga.iha.relay.server.http.protectedDelete
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.http.protectedPatch
import pl.miloszgilga.iha.relay.server.http.protectedPost
import pl.miloszgilga.iha.relay.server.http.protectedPut
import pl.miloszgilga.iha.relay.server.http.requireAuthenticatedUser
import pl.miloszgilga.iha.relay.server.http.validate
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.UserValidationRules.USERNAME_MAX
import pl.miloszgilga.iha.relay.server.security.UserValidationRules.USERNAME_MIN
import pl.miloszgilga.iha.relay.server.security.and
import pl.miloszgilga.iha.relay.server.security.isValidUsername
import pl.miloszgilga.iha.relay.server.security.permissionExpr
import pl.miloszgilga.iha.relay.server.service.CreatedUserResult
import pl.miloszgilga.iha.relay.server.service.PermissionOption
import pl.miloszgilga.iha.relay.server.service.RevokedPasswordResult
import pl.miloszgilga.iha.relay.server.service.UserService

internal data class PermissionSummaryDto(
  val name: String,
  val bitmask: String,
  val bit: Long,
  val isAdmin: Boolean,
  val usersCount: Int,
)

internal data class UserSummaryDto(
  val id: Long,
  val username: String,
  val isActive: Boolean,
  val permissionsMask: Long,
  val isSystemAccount: Boolean,
)

internal data class UsersListResponse(
  val users: List<UserSummaryDto>,
  val permissions: List<PermissionSummaryDto>,
)

internal data class PermissionOptionDto(
  val name: String,
  val bitmask: String,
  val bit: Long,
  val isAdmin: Boolean,
  val enabled: Boolean,
)

internal data class UserPrivilegesResponse(
  val user: UserSummaryDto,
  val permissions: List<PermissionOptionDto>,
)

internal data class CreateUserRequest(
  val username: String?,
  val isActive: Boolean = true,
  val privileges: List<String> = emptyList(),
) : Validatable {
  override fun validate() {
    validate {
      rule(
        selector = { it.username },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "username", "reason" to "required"),
        predicate = { !it.isNullOrBlank() },
      )
      rule(
        selector = { it.username },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf(
          "field" to "username",
          "pattern" to "${USERNAME_MIN}-${USERNAME_MAX} lowercase alphanumeric",
        ),
        predicate = { it == null || it.isValidUsername() },
      )
    }
  }
}

internal data class CreateUserResponse(
  val id: Long,
  val username: String,
  val isActive: Boolean,
  val permissionsMask: Long,
  val activationToken: String,
  val activationUrl: String,
  val activationExpiresAt: String,
)

internal data class UpdateUserPrivilegesRequest(
  val privileges: List<String> = emptyList(),
) : Validatable {
  override fun validate() {
    validate {
      rule(
        selector = { it.privileges },
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "privileges", "reason" to "unknown_permission"),
        predicate = { privileges ->
          val known = Permission.entries.mapTo(hashSetOf()) { it.name }
          privileges.all { it.trim().uppercase() in known }
        },
      )
    }
  }
}

internal data class UpdateAccountStateRequest(
  val isActive: Boolean,
)

internal data class RevokePasswordResponse(
  val userId: Long,
  val username: String,
  val mustChangePassword: Boolean,
  val activationToken: String,
  val activationUrl: String,
  val activationExpiresAt: String,
)

internal class UserRoutes(
  private val userService: UserService,
  private val sessionAuth: HttpSessionAuth,
  private val wsSessionRegistry: WsSessionRegistry,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    val panelAccess = permissionExpr(Permission.RELAY_PANEL_ACCESS)
    val panelReadUsers = panelAccess and permissionExpr(Permission.MANAGE_USERS_READ)
    val panelWriteUsers = panelAccess and permissionExpr(Permission.MANAGE_USERS_WRITE)
    path("/api/v1/users") {
      protectedGet(auth = sessionAuth, expression = panelReadUsers, handler = ::listUsers)
      protectedGet("/permissions", sessionAuth, expression = panelReadUsers, handler = ::listPermissionOptions)
      protectedPost(auth = sessionAuth, expression = panelWriteUsers, handler = ::createUser)
      path("/{userId}") {
        protectedGet("/privileges", sessionAuth, expression = panelReadUsers, handler = ::getUserPrivileges)
        protectedPut("/privileges", sessionAuth, expression = panelWriteUsers, handler = ::updateUserPrivileges)
        protectedPatch("/state", sessionAuth, expression = panelWriteUsers, handler = ::updateAccountState)
        protectedDelete(auth = sessionAuth, expression = panelWriteUsers, handler = ::deleteUser)
        protectedPost("/revoke-password", sessionAuth, expression = panelWriteUsers, handler = ::revokePassword)
      }
    }
  }

  @OpenApi(
    path = "/api/v1/users",
    methods = [HttpMethod.GET],
    summary = "List users and permission summary",
    description = "Requires MANAGE_USERS_READ permission.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = UsersListResponse::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
    ],
  )
  private fun listUsers(ctx: Context) {
    val (users, permissions) = runService { userService.getUsersOverview() }
    ctx.status(HttpStatus.OK)
    ctx.json(
      UsersListResponse(
        users = users.map { it.toDto() },
        permissions = permissions.map {
          PermissionSummaryDto(
            name = it.name,
            bitmask = it.bitmask,
            bit = it.bit,
            isAdmin = it.isAdmin,
            usersCount = it.usersCount,
          )
        },
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/users/permissions",
    methods = [HttpMethod.GET],
    summary = "List available permission options",
    description = "Requires MANAGE_USERS_READ permission.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = Array<PermissionOptionDto>::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
    ],
  )
  private fun listPermissionOptions(ctx: Context) {
    val options = runService { userService.getPermissionOptions() }
    ctx.status(HttpStatus.OK)
    ctx.json(options.map { it.toDto() })
  }

  @OpenApi(
    path = "/api/v1/users",
    methods = [HttpMethod.POST],
    summary = "Create user",
    description = "Requires MANAGE_USERS_WRITE permission.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = CreateUserRequest::class)],
    ),
    responses = [
      OpenApiResponse("201", content = [OpenApiContent(from = CreateUserResponse::class)]),
      OpenApiResponse("400", description = "Validation error"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
      OpenApiResponse("409", description = "User already exists"),
    ],
  )
  private fun createUser(ctx: Context) {
    val request = ctx.bodyAsClass<CreateUserRequest>().also { it.validate() }
    val username = request.username?.trim().orEmpty()
    val result: CreatedUserResult = runService {
      userService.createUser(
        username = username,
        isActive = request.isActive,
        privileges = request.privileges,
      )
    }
    ctx.applyNoStoreHeaders()
    ctx.status(HttpStatus.CREATED)
    ctx.json(
      CreateUserResponse(
        id = result.user.id,
        username = result.user.username,
        isActive = result.user.isActive,
        permissionsMask = result.user.permissionsMask,
        activationToken = result.activationToken,
        activationUrl = buildActivationUrl(result.activationToken),
        activationExpiresAt = result.activationExpiresAt.toString(),
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/users/{userId}/privileges",
    methods = [HttpMethod.GET],
    summary = "Get user privileges",
    description = "Requires MANAGE_USERS_READ permission.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [OpenApiParam(name = "userId", type = Long::class, required = true)],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = UserPrivilegesResponse::class)]),
      OpenApiResponse("400", description = "Invalid userId"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
      OpenApiResponse("404", description = "User not found"),
    ],
  )
  private fun getUserPrivileges(ctx: Context) {
    val userId = ctx.parseUserId()
    val (user, permissions) = runService { userService.getUserPrivileges(userId) }
    ctx.status(HttpStatus.OK)
    ctx.json(
      UserPrivilegesResponse(
        user = user.toDto(),
        permissions = permissions.map { it.toDto() },
      ),
    )
  }

  @OpenApi(
    path = "/api/v1/users/{userId}/privileges",
    methods = [HttpMethod.PUT],
    summary = "Update user privileges",
    description = "Requires MANAGE_USERS_WRITE permission. Cannot modify own privileges or system accounts.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [OpenApiParam(name = "userId", type = Long::class, required = true)],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = UpdateUserPrivilegesRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "Privileges updated"),
      OpenApiResponse("400", description = "Invalid request or userId"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden (self-action or system account)"),
      OpenApiResponse("404", description = "User not found"),
    ],
  )
  private fun updateUserPrivileges(ctx: Context) {
    val userId = ctx.parseUserId()
    val actor = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<UpdateUserPrivilegesRequest>().also { it.validate() }
    runService {
      userService.updateUserPrivileges(
        actorUserId = actor.id,
        targetUserId = userId,
        privileges = request.privileges,
      )
    }
    wsSessionRegistry.disconnectUserSessions(userId)
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/users/{userId}/state",
    methods = [HttpMethod.PATCH],
    summary = "Update account active state",
    description = "Requires MANAGE_USERS_WRITE permission. Cannot modify own account or system accounts.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [OpenApiParam(name = "userId", type = Long::class, required = true)],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = UpdateAccountStateRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "Account state updated"),
      OpenApiResponse("400", description = "Invalid request or userId"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden (self-action or system account)"),
      OpenApiResponse("404", description = "User not found"),
    ],
  )
  private fun updateAccountState(ctx: Context) {
    val userId = ctx.parseUserId()
    val actor = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<UpdateAccountStateRequest>()
    runService {
      userService.updateAccountState(actorUserId = actor.id, targetUserId = userId, isActive = request.isActive)
    }
    if (!request.isActive) {
      wsSessionRegistry.disconnectUserSessions(userId)
    }
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/users/{userId}",
    methods = [HttpMethod.DELETE],
    summary = "Delete user",
    description = "Requires MANAGE_USERS_WRITE permission. Cannot delete own account or system accounts.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [OpenApiParam(name = "userId", type = Long::class, required = true)],
    responses = [
      OpenApiResponse("204", description = "User deleted"),
      OpenApiResponse("400", description = "Invalid userId"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden (self-action or system account)"),
      OpenApiResponse("404", description = "User not found"),
    ],
  )
  private fun deleteUser(ctx: Context) {
    val userId = ctx.parseUserId()
    val actor = ctx.requireAuthenticatedUser()
    runService { userService.deleteUser(actorUserId = actor.id, targetUserId = userId) }
    wsSessionRegistry.disconnectUserSessions(userId)
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/users/{userId}/revoke-password",
    methods = [HttpMethod.POST],
    summary = "Revoke user password",
    description = "Requires MANAGE_USERS_WRITE permission. Cannot revoke own password or system accounts.",
    tags = ["Users"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [OpenApiParam(name = "userId", type = Long::class, required = true)],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = RevokePasswordResponse::class)]),
      OpenApiResponse("400", description = "Invalid userId"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden (self-action or system account)"),
      OpenApiResponse("404", description = "User not found"),
    ],
  )
  private fun revokePassword(ctx: Context) {
    val userId = ctx.parseUserId()
    val actor = ctx.requireAuthenticatedUser()
    val result: RevokedPasswordResult = runService {
      userService.revokePassword(actorUserId = actor.id, targetUserId = userId)
    }
    wsSessionRegistry.disconnectUserSessions(userId)
    ctx.applyNoStoreHeaders()
    ctx.status(HttpStatus.OK)
    ctx.json(
      RevokePasswordResponse(
        userId = result.userId,
        username = result.username,
        mustChangePassword = true,
        activationToken = result.activationToken,
        activationUrl = buildActivationUrl(result.activationToken),
        activationExpiresAt = result.activationExpiresAt.toString(),
      ),
    )
  }

  private fun buildActivationUrl(token: String): String = "activate#token=$token"
}

private fun Context.parseUserId(): Long =
  pathParam("userId").toLongOrNull()?.takeIf { it > 0 } ?: throw BadRequestApiException(
    code = ApiErrorCode.INVALID_BODY,
    details = mapOf("field" to "userId", "reason" to "must_be_positive_long"),
  )

private fun UserDetails.toDto(): UserSummaryDto = UserSummaryDto(
  id = id,
  username = username,
  isActive = isActive,
  permissionsMask = permissionsMask,
  isSystemAccount = isSystemAccount,
)

private fun PermissionOption.toDto(): PermissionOptionDto = PermissionOptionDto(
  name = name,
  bitmask = bitmask,
  bit = bit,
  isAdmin = isAdmin,
  enabled = enabled,
)
