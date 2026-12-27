package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.path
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
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.InternalServerErrorApiException
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.http.protectedPost
import pl.miloszgilga.iha.relay.server.http.requireAuthenticatedUser
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.and
import pl.miloszgilga.iha.relay.server.security.permissionExpr
import pl.miloszgilga.iha.relay.server.service.AccountSettings
import pl.miloszgilga.iha.relay.server.service.SettingsService
import pl.miloszgilga.iha.relay.server.service.SystemSettings

internal data class AccountSettingsDto(
  val omitDefaultPasswordCheck: Boolean,
)

// TODO: add some system settings
internal class SystemSettingsDto

internal data class UpdateAccountSettingsRequest(
  val omitDefaultPasswordCheck: Boolean = false,
)

// TODO: add some system settings
internal class UpdateSystemSettingsRequest

internal class SettingsRoutes(
  private val settingsService: SettingsService,
  private val sessionAuth: HttpSessionAuth,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    val panelAccess = permissionExpr(Permission.RELAY_PANEL_ACCESS)
    val panelReadSystem = panelAccess and permissionExpr(Permission.SYSTEM_SETTINGS_READ)
    val panelWriteSystem = panelAccess and permissionExpr(Permission.SYSTEM_SETTINGS_WRITE)
    path("/api/v1/settings") {
      path("/account") {
        protectedGet(auth = sessionAuth, expression = panelAccess, handler = ::getAccountSettings)
        protectedPost(auth = sessionAuth, expression = panelAccess, handler = ::updateAccountSettings)
      }
      path("/system") {
        protectedGet(auth = sessionAuth, expression = panelReadSystem, handler = ::getSystemSettings)
        protectedPost(auth = sessionAuth, expression = panelWriteSystem, handler = ::updateSystemSettings)
      }
    }
  }

  @OpenApi(
    path = "/api/v1/settings/account",
    methods = [HttpMethod.GET],
    summary = "Get account settings",
    tags = ["Settings"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = AccountSettingsDto::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun getAccountSettings(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val settings = settingsService.getAccountSettings(user.id, user.username)
    ctx.status(HttpStatus.OK)
    ctx.json(settings.toDto())
  }

  @OpenApi(
    path = "/api/v1/settings/system",
    methods = [HttpMethod.GET],
    summary = "Get system settings",
    description = "Requires SYSTEM_SETTINGS_READ permission.",
    tags = ["Settings"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = SystemSettingsDto::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
    ],
  )
  private fun getSystemSettings(ctx: Context) {
    ctx.requireAuthenticatedUser()
    val settings = settingsService.getSystemSettings()
    ctx.status(HttpStatus.OK)
    ctx.json(settings.toDto())
  }

  @OpenApi(
    path = "/api/v1/settings/account",
    methods = [HttpMethod.POST],
    summary = "Update account settings",
    tags = ["Settings"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = UpdateAccountSettingsRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "Account settings updated"),
      OpenApiResponse("400", description = "Invalid request body"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("500", description = "Failed to update account settings"),
    ],
  )
  private fun updateAccountSettings(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    val request = ctx.bodyAsClass<UpdateAccountSettingsRequest>()
    val updated = settingsService.updateAccountSettings(
      userId = user.id,
      omitDefaultPasswordCheck = request.omitDefaultPasswordCheck,
    )
    if (!updated) {
      throw InternalServerErrorApiException(
        code = ApiErrorCode.INTERNAL_ERROR,
        details = mapOf("reason" to "account_settings_update_failed"),
      )
    }
    ctx.status(HttpStatus.NO_CONTENT)
  }

  @OpenApi(
    path = "/api/v1/settings/system",
    methods = [HttpMethod.POST],
    summary = "Update system settings",
    description = "Requires SYSTEM_SETTINGS_WRITE permission.",
    tags = ["Settings"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    requestBody = OpenApiRequestBody(
      required = true,
      content = [OpenApiContent(from = UpdateSystemSettingsRequest::class)],
    ),
    responses = [
      OpenApiResponse("204", description = "System settings updated"),
      OpenApiResponse("400", description = "Invalid request body"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("403", description = "Forbidden"),
    ],
  )
  private fun updateSystemSettings(ctx: Context) {
    val user = ctx.requireAuthenticatedUser()
    ctx.bodyAsClass<UpdateSystemSettingsRequest>()
    settingsService.updateSystemSettings(user.id)
    ctx.status(HttpStatus.NO_CONTENT)
  }
}

private fun AccountSettings.toDto(): AccountSettingsDto = AccountSettingsDto(
  omitDefaultPasswordCheck = omitDefaultPasswordCheck,
)

private fun SystemSettings.toDto(): SystemSettingsDto = SystemSettingsDto()
