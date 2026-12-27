package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiResponse
import io.javalin.openapi.OpenApiSecurity
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.net.NetworkProvider
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.permissionExpr

internal data class DashboardResponse(
  val serverIp: String,
  val mdnsServiceName: String,
)

internal class DashboardRoutes(
  private val mdnsServiceName: String,
  private val sessionAuth: HttpSessionAuth,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    val panelAccess = permissionExpr(Permission.RELAY_PANEL_ACCESS)
    path("/api/v1/dashboard") {
      protectedGet(auth = sessionAuth, expression = panelAccess, handler = ::getDashboard)
    }
  }

  @OpenApi(
    path = "/api/v1/dashboard",
    methods = [HttpMethod.GET],
    summary = "Get dashboard network metadata",
    tags = ["Dashboard"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = DashboardResponse::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun getDashboard(ctx: Context) {
    val response = DashboardResponse(
      serverIp = NetworkProvider.lanInetAddress.hostAddress,
      mdnsServiceName = mdnsServiceName,
    )
    ctx.status(HttpStatus.OK)
    ctx.json(response)
  }
}
