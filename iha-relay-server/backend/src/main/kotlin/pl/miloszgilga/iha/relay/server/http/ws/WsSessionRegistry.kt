package pl.miloszgilga.iha.relay.server.http.ws

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.websocket.WsContext
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.NullNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

private val log = KotlinLogging.logger {}

internal data class WsMessage(
  val op: Int,
  val data: JsonNode,
)

internal data class WsSessionData(
  val sessionId: String,
  val ctx: WsContext,
  val user: UserDetails,
)

internal class WsSessionRegistry(
  private val permissionManager: PermissionManager<Permission>,
  private val objectMapper: ObjectMapper = jacksonObjectMapper()
) : Closeable {

  private val sessions = ConcurrentHashMap<String, WsSessionData>()
  private val virtualExecutor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

  val size: Int
    get() = sessions.size

  fun getUser(sessionId: String): UserDetails? = sessions[sessionId]?.user

  fun register(sessionId: String, ctx: WsContext, userDetails: UserDetails) {
    sessions[sessionId] = WsSessionData(sessionId, ctx, userDetails)
  }

  fun unregister(sessionId: String) {
    sessions.remove(sessionId)
  }

  fun sendTo(sessionId: String, op: OpCode, data: Any? = null) {
    val sessionData = sessions[sessionId] ?: run {
      log.warn { "Cannot send message: session $sessionId is unknown or closed" }
      return
    }
    val payload = serializeMessage(op, data)
    log.debug { "Sending op: $op to session: $sessionId" }
    dispatchSend(sessionId, sessionData.ctx, payload, "Direct send failed")
  }

  fun broadcast(op: OpCode, data: Any? = null, vararg requiredPermissions: Permission) {
    sessions.takeIf { it.isNotEmpty() } ?: run {
      log.debug { "Broadcast skipped: no active sessions for op: $op" }
      return
    }
    val payload = serializeMessage(op, data)
    log.debug {
      "Broadcasting op: $op (with data: $data) to $size active clients " +
        "(required permissions: ${requiredPermissions.toList()})"
    }
    sessions.values
      .filter { it.canReceive(requiredPermissions) }
      .forEach { (sessionId, ctx, _) ->
        virtualExecutor.submit {
          dispatchSend(sessionId, ctx, payload, "Broadcast failed")
        }
      }
  }

  private fun serializeMessage(op: OpCode, data: Any?): String =
    objectMapper.writeValueAsString(createWsMessage(op, data))

  private fun WsSessionData.canReceive(requiredPermissions: Array<out Permission>): Boolean =
    ctx.session.isOpen && (
      requiredPermissions.isEmpty() ||
        permissionManager.hasAnyPermission(user.permissionsMask, *requiredPermissions)
      )

  private fun dispatchSend(sessionId: String, ctx: WsContext, payload: String, errorPrefix: String) {
    runCatching { ctx.send(payload) }
      .onFailure { ex -> log.error(ex) { "$errorPrefix for session $sessionId: ${ex.message}" } }
  }

  private fun createWsMessage(op: OpCode, data: Any?): WsMessage {
    val node = when (data) {
      null -> NullNode.instance
      is JsonNode -> data
      else -> objectMapper.valueToTree(data)
    }
    return WsMessage(op = op.code, data = node)
  }

  override fun close() {
    virtualExecutor.shutdown()
  }
}
