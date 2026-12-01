package pl.miloszgilga.iha.relay.server.mqtt

import tools.jackson.databind.node.ObjectNode
import java.util.concurrent.CountDownLatch

internal class MqttSimpleTestHandler(private val latch: CountDownLatch) : MqttMessageHandler {
  var lastReceivedPayload: ObjectNode? = null
    private set

  override val topic: MqttInboundTopic = MqttTestInboundTopic.SIMPLE_TEST_TOPIC

  override fun handle(ctx: MqttMessageContext) {
    lastReceivedPayload = ctx.payload
    latch.countDown()
  }
}
