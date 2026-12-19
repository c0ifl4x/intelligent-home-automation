package pl.miloszgilga.iha.relay.server.http.ws

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.http.flattenPayload
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode
import tools.jackson.module.kotlin.jacksonObjectMapper

private val log = KotlinLogging.logger {}

internal class WsRouter(
  private val sessionRegistry: WsSessionRegistry,
  private val permissionManager: PermissionManager<Permission>,
  private val objectMapper: ObjectMapper = jacksonObjectMapper()
) {
  private val handlers = HashMap<OpCode, WsMessageHandler>()
  private val fallback = OpCode.unknown

  fun registerHandler(handler: WsMessageHandler) {
    handlers[handler.opCode] = handler
    log.info { "Registered handler for OpCode: ${handler.opCode}" }
  }

  fun route(rawMessage: String, sessionId: String) {
    try {
      val root = objectMapper.readTree(rawMessage)
      val opNode = root.get("op")
      if (opNode == null || !opNode.isInt) {
        log.warn { "Missing or invalid 'op' field from session: $sessionId, payload=${rawMessage.flattenPayload()}" }
        return
      }
      val rawOp = opNode.asInt()
      val opCode = OpCode.fromInt(rawOp, fallback)
      log.debug { "Raw: $rawOp, category: ${opCode.category}, action: ${opCode.actionCode}" }

      val payload: ObjectNode = when (val dataNode = root.get("data")) {
        null -> objectMapper.createObjectNode()
        is ObjectNode -> dataNode
        else -> when {
          dataNode.isNull -> objectMapper.createObjectNode()
          else -> {
            log.warn {
              "Invalid data format from $sessionId, expected ObjectNode or null, data=${
                dataNode.toString().flattenPayload()
              }"
            }
            return
          }
        }
      }
      when (val handler = handlers[opCode]) {
        null -> log.warn { "No handler for category: ${opCode.category}, action: ${opCode.actionCode}" }
        else -> dispatchHandler(handler, sessionId, payload)
      }
    } catch (ex: Exception) {
      log.error(ex) { "Processing error: ${ex.message} | raw=${rawMessage.flattenPayload()}" }
    }
  }

  private fun dispatchHandler(handler: WsMessageHandler, sessionId: String, payload: ObjectNode) {
    if (handler.requiredPermissions.isNotEmpty()) {
      val user = sessionRegistry.getUser(sessionId)
      val perms = handler.requiredPermissions.toTypedArray()
      val allowed = user != null && when {
        handler.requireAllPermissions -> permissionManager.hasAllPermissions(user.permissionsMask, *perms)
        else -> permissionManager.hasAnyPermission(user.permissionsMask, *perms)
      }
      if (!allowed) {
        log.warn {
          "WS op ${handler.opCode} DENIED for session $sessionId (user=${user?.username ?: "unknown"}, " +
            "required=${handler.requiredPermissions})"
        }
        sessionRegistry.sendTo(sessionId, AppOpCode.FORBIDDEN)
        return
      }
    }
    handler.handle(sessionId, payload)
  }
}
