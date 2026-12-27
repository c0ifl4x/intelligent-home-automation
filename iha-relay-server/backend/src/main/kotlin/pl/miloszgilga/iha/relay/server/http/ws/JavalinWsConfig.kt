package pl.miloszgilga.iha.relay.server.http.ws

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.http.UnauthorizedResponse
import io.javalin.router.JavalinDefaultRoutingApi
import io.javalin.websocket.WsConfig
import io.javalin.websocket.WsContext
import pl.miloszgilga.iha.relay.server.http.SID_COOKIE_NAME
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.flattenPayload
import pl.miloszgilga.iha.relay.server.security.AuthenticatedSession
import pl.miloszgilga.iha.relay.server.security.Authenticator
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import java.util.UUID
import javax.security.auth.login.LoginException

private val log = KotlinLogging.logger {}

internal fun registerAuthenticatedWebSocket(
  routes: JavalinDefaultRoutingApi,
  path: String,
  wsAuthenticator: WsAuthenticator,
  wsConfig: JavalinWsConfig,
) {
  routes.wsBeforeUpgrade(path) { ctx ->
    try {
      val session = wsAuthenticator.authenticate(
        headerToken = ctx.header(SID_HEADER_NAME),
        cookieToken = ctx.cookie(SID_COOKIE_NAME),
      )
      ctx.attribute(WS_SESSION_ATTR, session)
      ctx.attribute(WS_USER_ATTR, session.userDetails)
    } catch (ex: LoginException) {
      log.warn { "WS upgrade rejected for ${ctx.ip()}: ${ex.message}" }
      throw UnauthorizedResponse(ex.message ?: "Unauthorized")
    }
  }
  routes.ws(path) { ws ->
    wsConfig.configure(ws)
  }
}

internal class WsAuthenticator(private val authenticator: Authenticator) {
  fun authenticate(headerToken: String?, cookieToken: String?): AuthenticatedSession = authenticator.authenticate(
    headerToken = headerToken,
    cookieToken = cookieToken,
    renewTtlSeconds = null,
  )
}

internal class JavalinWsConfig(
  private val wsAuthenticator: WsAuthenticator,
  private val wsRouter: WsRouter,
  private val wsSessionRegistry: WsSessionRegistry,
  private val permissionManager: PermissionManager<Permission>,
) {
  fun configure(ws: WsConfig) {
    ws.onConnect { ctx ->
      try {
        val authSession = resolveSession(ctx)
        val userDetails = authSession.userDetails
        val wsSessionId = UUID.randomUUID().toString()
        ctx.attribute(WS_SESSION_ID_ATTR, wsSessionId)
        wsSessionRegistry.register(
          sessionId = wsSessionId,
          ctx = ctx,
          userDetails = userDetails,
          authToken = authSession.sessionId,
        )
        log.info {
          val perms = permissionManager.getActivePermissionsAsStrings(userDetails.permissionsMask)
          "New client connected, session ID: $wsSessionId, permissions: $perms, active clients: ${wsSessionRegistry.size}"
        }
      } catch (ex: LoginException) {
        log.error(ex) { "Unable to authenticate to WS, cause: ${ex.message}" }
        ctx.closeSession(WS_CLOSE_POLICY_VIOLATION, "Unauthorized")
      }
    }
    ws.onMessage { ctx ->
      val sessionId = ctx.attribute<String>(WS_SESSION_ID_ATTR) ?: return@onMessage
      val message = ctx.message()
      log.debug { "Received raw message from $sessionId: ${message.flattenPayload()}" }
      wsRouter.route(message, sessionId)
    }
    ws.onClose { ctx ->
      val sessionId = ctx.attribute<String>(WS_SESSION_ID_ATTR)
      log.info {
        "Client disconnected: ${sessionId ?: WS_UNKNOWN_SESSION}, reason: ${ctx.reason() ?: ""}, active clients: ${
          (wsSessionRegistry.size - 1).coerceAtLeast(
            0
          )
        }"
      }
      if (sessionId != null) {
        wsSessionRegistry.unregister(sessionId)
      }
    }
    ws.onError { ctx ->
      val sessionId = ctx.attribute<String>(WS_SESSION_ID_ATTR)
      val cause = ctx.error()
      log.error(cause) { "Error occurred for session ${sessionId ?: WS_UNKNOWN_SESSION}: ${cause?.message}" }
      if (sessionId != null) {
        wsSessionRegistry.unregister(sessionId)
      }
    }
  }

  private fun resolveSession(ctx: WsContext): AuthenticatedSession {
    val preAuthenticated = ctx.attribute<AuthenticatedSession>(WS_SESSION_ATTR)
    if (preAuthenticated != null && preAuthenticated.userDetails.isActive) {
      return preAuthenticated
    }
    return wsAuthenticator.authenticate(
      headerToken = ctx.header(SID_HEADER_NAME),
      cookieToken = ctx.cookie(SID_COOKIE_NAME),
    )
  }
}
