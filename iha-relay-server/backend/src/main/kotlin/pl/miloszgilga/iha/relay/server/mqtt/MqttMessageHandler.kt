package pl.miloszgilga.iha.relay.server.mqtt

import io.github.oshai.kotlinlogging.KotlinLogging
import pl.miloszgilga.iha.relay.server.db.metrics.EnvMetricBatchWriter
import pl.miloszgilga.iha.relay.server.db.metrics.EnvMetricRecord
import pl.miloszgilga.iha.relay.server.http.ws.AppOpCode
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.security.Permission
import tools.jackson.databind.node.ObjectNode
import java.time.Instant

private val log = KotlinLogging.logger {}

internal data class MqttMessageContext(
  val deviceMac: String,
  val clientId: String,
  val topic: String,
  val payload: ObjectNode,
)

internal interface MqttMessageHandler {
  val topic: MqttTopic

  fun handle(ctx: MqttMessageContext)
}

internal class MqttDoorbellOnRingEventHandler(private val wsSessionRegistry: WsSessionRegistry) : MqttMessageHandler {
  override val topic: MqttInboundTopic = MqttAppInboundTopic.DOORBELL_ON_RING

  override fun handle(ctx: MqttMessageContext) {
    // TODO: persist in db
    wsSessionRegistry.broadcast(AppOpCode.DOORBELL_RING)
  }
}

internal class MqttEnvStatusHandler(
  private val wsSessionRegistry: WsSessionRegistry,
  private val envMetricWriter: EnvMetricBatchWriter,
) : MqttMessageHandler {
  override val topic: MqttInboundTopic = MqttAppInboundTopic.ENV_STATUS

  override fun handle(ctx: MqttMessageContext) {
    val tempNode = ctx.payload.path("temp")
    when {
      tempNode.isNumber -> {
        envMetricWriter.enqueue(
          EnvMetricRecord(
            deviceMac = ctx.deviceMac,
            temperature = tempNode.floatValue(),
            recordedAtUtc = Instant.now().toEpochMilli(),
          )
        )
        ctx.payload.put("deviceMac", ctx.deviceMac)
        wsSessionRegistry.broadcast(AppOpCode.ENV_STATUS, ctx.payload, Permission.ENV_STATUS_VIEWER)
      }

      else -> log.warn { "Invalid ENV_STATUS payload from ${ctx.deviceMac}: ${ctx.payload}" }
    }
  }
}

internal class MqttOnDoorbellClientRingHandler(private val wsSessionRegistry: WsSessionRegistry) : MqttMessageHandler {
  override val topic: MqttInboundTopic = MqttAppInboundTopic.ON_DOORBELL_RING

  override fun handle(ctx: MqttMessageContext) {
    // TODO: persist in db
    wsSessionRegistry.broadcast(AppOpCode.DOORBELL_MANUALLY_RING)
  }
}

internal class MqttOnDoorbellModeSetHandler(private val wsSessionRegistry: WsSessionRegistry) : MqttMessageHandler {
  override val topic: MqttInboundTopic = MqttAppInboundTopic.ON_DOORBELL_MODE_SET

  override fun handle(ctx: MqttMessageContext) {
    val isSilent = ctx.payload.path("is_silent").booleanValue(false)
    // TODO: persist in db
    wsSessionRegistry.broadcast(
      AppOpCode.DOORBELL_MODE_SET,
      mapOf(
        "isSilent" to isSilent,
        "updatedAt" to System.currentTimeMillis(),
      ),
    )
  }
}
