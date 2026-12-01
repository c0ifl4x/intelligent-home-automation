package pl.miloszgilga.iha.relay.server.mqtt

import io.github.oshai.kotlinlogging.KotlinLogging
import io.moquette.interception.AbstractInterceptHandler
import io.moquette.interception.messages.InterceptConnectMessage
import io.moquette.interception.messages.InterceptConnectionLostMessage
import io.moquette.interception.messages.InterceptDisconnectMessage
import io.moquette.interception.messages.InterceptPublishMessage
import io.netty.util.ReferenceCountUtil
import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.node.ObjectNode
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.util.concurrent.ExecutorService

private val log = KotlinLogging.logger {}

internal class MqttPublishHandler(
  handlers: Set<MqttMessageHandler>,
  private val executorService: ExecutorService,
  private val connectionCallback: MqttConnectionCallback,
  private val objectMapper: ObjectMapper = jacksonObjectMapper(),
) : AbstractInterceptHandler() {

  private val routes: Map<String, MqttMessageHandler> = handlers
    .associateBy { it.topic.path }
    .onEach { (path, _) -> log.info { "Registered handler for topic: $path" } }

  override fun getID(): String = "vt-mqtt-publisher-handler"

  // Netty executes intercept callbacks synchronously on its i/o event loop thread and immediately
  // recycles message objects or releases native bytebuf memory once the callback returns
  // all required fields and payloads must be extracted into immutable local variables (and bytebufs
  // explicitly released) before dispatching tasks to the worker executor to avoid illegal reference
  // count exceptions, memory leaks, or race conditions on pooled Netty structures

  override fun onPublish(msg: InterceptPublishMessage) {
    val topic = msg.topicName
    val username = msg.username
    val clientId = msg.clientID
    val rawPayload = msg.extractPayloadAndRelease()
    executorService.submit { processMessage(topic, username, clientId, rawPayload) }
  }

  override fun onConnect(msg: InterceptConnectMessage) {
    val clientId = msg.clientID
    val username = msg.username
    notifyConnection { onConnected(clientId, username) }
  }

  override fun onConnectionLost(msg: InterceptConnectionLostMessage) {
    val clientId = msg.clientID
    notifyConnection { onDisconnected(clientId, false) }
  }

  override fun onDisconnect(msg: InterceptDisconnectMessage) {
    val clientId = msg.clientID
    notifyConnection { onDisconnected(clientId, true) }
  }

  override fun onSessionLoopError(throwable: Throwable) {
    log.error(throwable) { "Session loop error in $id" }
  }

  private inline fun notifyConnection(crossinline action: MqttConnectionCallback.() -> Unit) {
    executorService.submit { connectionCallback.action() }
  }

  private fun InterceptPublishMessage.extractPayloadAndRelease(): String = when (val buffer = payload) {
    null -> ""
    else -> try {
      buffer.toString(Charsets.UTF_8)
    } finally {
      ReferenceCountUtil.release(buffer) // release Netty's native memory
    }
  }

  private fun processMessage(topic: String, username: String?, clientId: String, payload: String) {
    val handler = routes[topic] ?: run {
      log.trace { "Message rejected - no registered handler for topic: $topic" }
      return
    }
    val deviceMac = username?.lowercase()?.takeIf { it.isNotBlank() } ?: run {
      log.warn { "Message rejected on topic $topic - missing authenticated username (clientId: $clientId)" }
      return
    }
    when {
      payload.isBlank() -> {
        log.debug { "Received empty payload for topic: $topic from $deviceMac, executing handler with empty JSON." }
        safeInvokeHandler(handler, MqttMessageContext(deviceMac, clientId, topic, objectMapper.createObjectNode()))
      }

      else -> parseAndHandleJson(handler, deviceMac, clientId, topic, payload)
    }
  }

  private fun parseAndHandleJson(
    handler: MqttMessageHandler,
    deviceMac: String,
    clientId: String,
    topic: String,
    payload: String,
  ) = try {
    when (val tree = objectMapper.readTree(payload)) {
      is ObjectNode -> safeInvokeHandler(handler, MqttMessageContext(deviceMac, clientId, topic, tree))
      else -> log.warn { "Payload for topic $topic from $deviceMac is not a JSON Object, received: $payload" }
    }
  } catch (ex: JacksonException) {
    log.warn(ex) { "Invalid JSON syntax for topic $topic from $deviceMac, payload: '$payload'" }
  }

  private fun safeInvokeHandler(handler: MqttMessageHandler, ctx: MqttMessageContext) = try {
    handler.handle(ctx)
  } catch (ex: Exception) {
    log.error(ex) {
      "Error occurred while executing handler for topic: ${handler.topic.path} " +
        "(device: ${ctx.deviceMac}), error: ${ex.message}"
    }
  }
}
