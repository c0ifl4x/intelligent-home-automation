package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.ApiBuilder.path
import io.javalin.apibuilder.EndpointGroup
import io.javalin.http.Context
import io.javalin.http.HttpStatus
import io.javalin.openapi.HttpMethod
import io.javalin.openapi.OpenApi
import io.javalin.openapi.OpenApiContent
import io.javalin.openapi.OpenApiParam
import io.javalin.openapi.OpenApiResponse
import io.javalin.openapi.OpenApiSecurity
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.http.exception.BadRequestApiException
import pl.miloszgilga.iha.relay.server.http.exception.runService
import pl.miloszgilga.iha.relay.server.http.protectedDelete
import pl.miloszgilga.iha.relay.server.http.protectedGet
import pl.miloszgilga.iha.relay.server.http.requireAuthenticatedUser
import pl.miloszgilga.iha.relay.server.http.sessionId
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.service.SessionService
import pl.miloszgilga.iha.relay.server.service.UserSessionItem
import pl.miloszgilga.iha.relay.server.service.UserSessionsResult
import java.time.Instant

internal data class SessionSummaryDto(
  val id: String,
  val isCurrent: Boolean,
  val createdAt: Instant,
  val expiresAt: Instant,
  val userAgent: String?,
)

internal data class SessionsListResponse(
  val currentSessionId: String,
  val sessions: List<SessionSummaryDto>,
)

internal data class RevokeOtherSessionsResponse(
  val revokedCount: Int,
)

internal class SessionRoutes(
  private val sessionAuth: HttpSessionAuth,
  private val sessionService: SessionService,
  private val wsSessionRegistry: WsSessionRegistry,
) : RouteRegistrar {

  override fun register(): EndpointGroup = EndpointGroup {
    path("/api/v1/sessions") {
      protectedGet(auth = sessionAuth, handler = ::listMySessions)
      protectedDelete("/others", sessionAuth, handler = ::revokeOtherSessions)
      protectedDelete("/{sessionId}", sessionAuth, handler = ::revokeSession)
    }
  }

  @OpenApi(
    path = "/api/v1/sessions",
    methods = [HttpMethod.GET],
    summary = "List active sessions",
    description = "Returns all active sessions belonging to the authenticated user.",
    tags = ["Sessions"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = SessionsListResponse::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun listMySessions(ctx: Context) {
    val userDetails = ctx.requireAuthenticatedUser()
    val sessionId = ctx.sessionId()
    val result = runService {
      sessionService.getActiveSessions(
        userId = userDetails.id,
        currentSessionId = sessionId,
      )
    }
    ctx.status(HttpStatus.OK)
    ctx.json(result.toResponse())
  }

  @OpenApi(
    path = "/api/v1/sessions/others",
    methods = [HttpMethod.DELETE],
    summary = "Revoke other sessions",
    description = "Deletes all active sessions for the authenticated user except the current one.",
    tags = ["Sessions"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    responses = [
      OpenApiResponse("200", content = [OpenApiContent(from = RevokeOtherSessionsResponse::class)]),
      OpenApiResponse("401", description = "Unauthorized"),
    ],
  )
  private fun revokeOtherSessions(ctx: Context) {
    val userDetails = ctx.requireAuthenticatedUser()
    val sessionId = ctx.sessionId()
    val revokedCount = runService {
      sessionService.revokeOtherSessions(
        userId = userDetails.id,
        currentSessionId = sessionId,
      )
    }
    if (revokedCount > 0) {
      wsSessionRegistry.disconnectOtherUserSessions(
        userId = userDetails.id,
        keepToken = sessionId,
      )
    }
    ctx.status(HttpStatus.OK)
    ctx.json(RevokeOtherSessionsResponse(revokedCount = revokedCount))
  }

  @OpenApi(
    path = "/api/v1/sessions/{sessionId}",
    methods = [HttpMethod.DELETE],
    summary = "Revoke session by ID",
    description = "Deletes a single session owned by the authenticated user. Current session cannot be revoked.",
    tags = ["Sessions"],
    security = [OpenApiSecurity(name = "SessionHeaderAuth")],
    pathParams = [
      OpenApiParam(name = "sessionId", description = "Session identifier", required = true),
    ],
    responses = [
      OpenApiResponse("204", description = "Session revoked"),
      OpenApiResponse("400", description = "Invalid or current session"),
      OpenApiResponse("401", description = "Unauthorized"),
      OpenApiResponse("404", description = "Session not found"),
    ],
  )
  private fun revokeSession(ctx: Context) {
    val userDetails = ctx.requireAuthenticatedUser()
    val sessionId = ctx.sessionId()
    val targetSessionId = ctx.pathParam("sessionId").trim()
    if (targetSessionId.isEmpty()) {
      throw BadRequestApiException(
        code = ApiErrorCode.INVALID_BODY,
        details = mapOf("field" to "sessionId", "reason" to "blank"),
      )
    }
    runService {
      sessionService.revokeSession(
        userId = userDetails.id,
        currentSessionId = sessionId,
        targetSessionId = targetSessionId,
      )
    }
    wsSessionRegistry.disconnectSessionByToken(targetSessionId)
    ctx.status(HttpStatus.NO_CONTENT)
  }
}

private fun UserSessionsResult.toResponse(): SessionsListResponse = SessionsListResponse(
  currentSessionId = currentSessionId,
  sessions = sessions.map { it.toDto() },
)

private fun UserSessionItem.toDto(): SessionSummaryDto = SessionSummaryDto(
  id = sessionId,
  isCurrent = isCurrent,
  createdAt = createdAt,
  expiresAt = expiresAt,
  userAgent = userAgent,
)
