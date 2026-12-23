package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.get
import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiResponse
import pl.miloszgilga.iha.relay.server.AppBuildConfig
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar

internal data class ServerInfoResponse(
  val compilationHash: String,
  val compilationLongHash: String,
  val timestampMs: Long,
)

internal class ServerInfoRoutes : RouteRegistrar {
  override fun register(): EndpointGroup = EndpointGroup {
    path("/api/v1/info") {
      get("", ::getServerInfo)
    }
  }

  @OpenApi(
    path = "/api/v1/info",
    methods = [HttpMethod.GET],
    summary = "Get server build metadata",
    description = "Public endpoint returning compilation hash and build timestamp.",
    tags = ["Server"],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = ServerInfoResponse::class)]),
    ],
  )
  private fun getServerInfo(ctx: Context) {
    ctx.status(HttpStatus.OK)
    ctx.json(
      ServerInfoResponse(
        compilationHash = AppBuildConfig.COMPILATION_HASH,
        compilationLongHash = AppBuildConfig.COMPILATION_LONG_HASH,
        timestampMs = AppBuildConfig.BUILD_TIMESTAMP_MS,
      ),
    )
  }
}
