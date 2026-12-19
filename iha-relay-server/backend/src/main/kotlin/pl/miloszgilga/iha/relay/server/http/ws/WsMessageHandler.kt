package pl.miloszgilga.iha.relay.server.http.ws

import io.netty.handler.codec.mqtt.MqttQoS
import pl.miloszgilga.iha.relay.server.mqtt.MqttAppOutboundTopic
import pl.miloszgilga.iha.relay.server.mqtt.MqttService
import pl.miloszgilga.iha.relay.server.security.Permission
import tools.jackson.databind.node.ObjectNode

internal interface WsMessageHandler {
  val opCode: OpCode

  val requiredPermissions: Set<Permission>
    get() = emptySet()

  val requireAllPermissions: Boolean
    get() = false

  fun handle(sessionId: String, data: ObjectNode)
}

internal class DoorbellModeSetHandler(
  private val mqttService: MqttService,
  private val wsSessionRegistry: WsSessionRegistry,
) : WsMessageHandler {
  override val opCode: OpCode = AppOpCode.DOORBELL_MODE_SET

  override val requiredPermissions: Set<Permission> = setOf(Permission.DOORBELL_CONTROL)

  override fun handle(sessionId: String, data: ObjectNode) {
    mqttService.publish(MqttAppOutboundTopic.DOORBELL_MODE_SET, MqttQoS.AT_LEAST_ONCE, true, data)
    wsSessionRegistry.broadcast(opCode)
  }
}

internal class DoorbellRingHandler(
  private val mqttService: MqttService,
  private val wsSessionRegistry: WsSessionRegistry,
) : WsMessageHandler {
  override val opCode: OpCode = AppOpCode.DOORBELL_MANUALLY_RING

  override val requiredPermissions: Set<Permission> = setOf(Permission.DOORBELL_CONTROL)

  override fun handle(sessionId: String, data: ObjectNode) {
    mqttService.publish(MqttAppOutboundTopic.DOORBELL_RING, MqttQoS.AT_LEAST_ONCE, false)
    wsSessionRegistry.broadcast(opCode)
  }
}

internal class HeartbeatHandler(
  private val wsSessionRegistry: WsSessionRegistry,
) : WsMessageHandler {
  override val opCode: OpCode = AppOpCode.HEARTBEAT

  override fun handle(sessionId: String, data: ObjectNode) {
    wsSessionRegistry.sendTo(sessionId, AppOpCode.HEARTBEAT)
  }
}
