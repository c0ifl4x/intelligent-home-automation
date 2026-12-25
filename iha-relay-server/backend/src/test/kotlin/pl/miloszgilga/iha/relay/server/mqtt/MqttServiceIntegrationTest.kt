package pl.miloszgilga.iha.relay.server.mqtt

import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.security.SecureRandom
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

private const val TEST_CLIENT_ID = "PahoTestClient"
private const val TEST_PORT = 11883

internal class MqttServiceIntegrationTest {
  @TempDir
  lateinit var tempDir: Path

  private lateinit var latch: CountDownLatch
  private lateinit var simpleTestHandler: MqttSimpleTestHandler
  private lateinit var mqttService: MqttService
  private lateinit var testPassword: CharArray

  @BeforeEach
  fun startBroker() {
    testPassword = createTestPassword()
    latch = CountDownLatch(1)
    simpleTestHandler = MqttSimpleTestHandler(latch)
    mqttService = MqttService(
      port = TEST_PORT,
      authenticator = MqttUserPassAuthenticator(TEST_CLIENT_ID, testPassword),
      brokerClientId = "TestBroker",
      storeDir = tempDir,
      messageHandlers = setOf(simpleTestHandler),
      connectionCallback = MqttConnectionHandler()
    ).apply { init() }
  }

  @AfterEach
  fun tearDown() {
    mqttService.runCatching { close() }
  }

  @Test
  fun `publish message through network and verify handler logic`() {
    // given
    val topic = MqttTestInboundTopic.SIMPLE_TEST_TOPIC.path
    val jsonPayload = """{"temperature": 22.5, "sensor": "DHT22"}"""
    val options = MqttConnectOptions().apply {
      userName = TEST_CLIENT_ID
      password = testPassword
    }
    val client = MqttClient("tcp://localhost:$TEST_PORT", TEST_CLIENT_ID)
    // when
    val completed = try {
      client.connect(options)
      val message = MqttMessage(jsonPayload.toByteArray()).apply { qos = 1 }
      client.publish(topic, message)
      latch.await(3, TimeUnit.SECONDS)
    } finally {
      if (client.isConnected) {
        client.disconnect()
      }
      client.close()
    }
    // then
    completed.shouldBeTrue()
    val result = simpleTestHandler.lastReceivedPayload.shouldNotBeNull()
    result["temperature"].asDouble() shouldBe 22.5
    result["sensor"].asString() shouldBe "DHT22"
  }

  private fun createTestPassword(): CharArray = HexFormat.of()
    .formatHex(ByteArray(32).also { SecureRandom().nextBytes(it) })
    .toCharArray()
}
