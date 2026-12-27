package pl.miloszgilga.iha.relay.server.http.ws

import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.seedUser
import pl.miloszgilga.iha.relay.server.http.BaseHttpIntegrationTest
import pl.miloszgilga.iha.relay.server.http.SID_COOKIE_NAME
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.security.Permission
import tools.jackson.databind.node.ObjectNode
import java.net.URI
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal class WebSocketIntegrationTest : BaseHttpIntegrationTest() {
  private lateinit var adminSessionId: String
  private lateinit var viewerSessionId: String
  private lateinit var inactiveSessionId: String
  private lateinit var expiredSessionId: String
  private lateinit var openSockets: MutableList<WebSocket>

  override fun seedFixtures() {
    userRepository.seedUser(
      details = UserDetails(
        id = 1L,
        username = "admin",
        isActive = true,
        permissionsMask = 1L, // ADMIN
        isSystemAccount = true,
      ),
      rawPassword = "secret",
    )
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "viewer",
        isActive = true,
        permissionsMask = 2L, // ENV_STATUS_VIEWER
        isSystemAccount = false,
      ),
      rawPassword = "secret",
    )
    userRepository.seedUser(
      details = UserDetails(
        id = 3L,
        username = "inactive",
        isActive = false,
        permissionsMask = Permission.ADMIN.bit,
        isSystemAccount = false,
      ),
      rawPassword = "secret",
    )
    adminSessionId = UUID.randomUUID().toString()
    viewerSessionId = UUID.randomUUID().toString()
    inactiveSessionId = UUID.randomUUID().toString()
    expiredSessionId = UUID.randomUUID().toString()
    val now = Instant.now()
    sessionRepository.createSession(
      sessionId = adminSessionId,
      userId = 1L,
      createdAt = now,
      expiresAt = now.plusSeconds(3600),
      userAgent = "ws-test-admin",
    )
    sessionRepository.createSession(
      sessionId = viewerSessionId,
      userId = 2L,
      createdAt = now,
      expiresAt = now.plusSeconds(3600),
      userAgent = "ws-test-viewer",
    )
    sessionRepository.createSession(
      sessionId = inactiveSessionId,
      userId = 3L,
      createdAt = now,
      expiresAt = now.plusSeconds(3600),
      userAgent = "ws-test-inactive",
    )
    sessionRepository.createSession(
      sessionId = expiredSessionId,
      userId = 1L,
      createdAt = now.minusSeconds(3660),
      expiresAt = now.minusSeconds(60),
      userAgent = "ws-test-expired",
    )
  }

  override fun wsMessageHandlers(): Set<WsMessageHandler> = setOf(
    HeartbeatHandler(wsSessionRegistry),
    object : WsMessageHandler {
      override val opCode: OpCode = AppOpCode.DOORBELL_MODE_SET
      override val requiredPermissions: Set<Permission> = setOf(Permission.ADMIN)
      override fun handle(sessionId: String, data: ObjectNode) {
        wsSessionRegistry.broadcast(opCode, data, Permission.ADMIN)
      }
    },
  )

  @BeforeEach
  fun initSockets() {
    openSockets = mutableListOf()
  }

  @AfterEach
  fun closeSockets() {
    openSockets.forEach { ws ->
      ws.runCatching { sendClose(WebSocket.NORMAL_CLOSURE, "test cleanup").join() }
    }
    wsSessionRegistry.runCatching { close() }
  }

  @Test
  fun `reject handshake with 401 when session header is missing`() {
    // given
    val wsUri = URI.create("ws://localhost:$port/v1")
    val listener = RecordingListener(CountDownLatch(1))
    // when
    val error = runCatching {
      client.newWebSocketBuilder()
        .buildAsync(wsUri, listener)
        .get(5, TimeUnit.SECONDS)
    }.exceptionOrNull()
    // then
    assertHandshakeUnauthorized(error)
  }

  @Test
  fun `reject handshake when user is inactive`() {
    // given
    val wsUri = URI.create("ws://localhost:$port/v1")
    val listener = RecordingListener(CountDownLatch(1))
    // when
    val error = runCatching {
      client.newWebSocketBuilder()
        .header(SID_HEADER_NAME, inactiveSessionId)
        .buildAsync(wsUri, listener)
        .get(5, TimeUnit.SECONDS)
    }.exceptionOrNull()
    // then
    assertHandshakeUnauthorized(error)
  }

  @Test
  fun `reject handshake when session is expired`() {
    // given
    val wsUri = URI.create("ws://localhost:$port/v1")
    val listener = RecordingListener(CountDownLatch(1))
    // when
    val error = runCatching {
      client.newWebSocketBuilder()
        .header(SID_HEADER_NAME, expiredSessionId)
        .buildAsync(wsUri, listener)
        .get(5, TimeUnit.SECONDS)
    }.exceptionOrNull()
    // then
    assertHandshakeUnauthorized(error)
  }

  @Test
  fun `authenticate websocket using cookie when header is absent`() {
    // given
    val latch = CountDownLatch(1)
    val listener = RecordingListener(latch)
    val wsUri = URI.create("ws://localhost:$port/v1")
    val ws = client.newWebSocketBuilder()
      .header("Cookie", "$SID_COOKIE_NAME=$adminSessionId")
      .buildAsync(wsUri, listener)
      .get(5, TimeUnit.SECONDS)
      .also { openSockets += it }
    // when
    ws.sendText("""{"op":${AppOpCode.HEARTBEAT.code},"data":{}}""", true).join()
    val received = latch.await(3, TimeUnit.SECONDS)
    // then
    received shouldBe true
    listener.messages.first() shouldContain """"op":${AppOpCode.HEARTBEAT.code}"""
  }

  @Test
  fun `heartbeat returns HEARTBEAT opcode for authenticated session`() {
    // given
    val latch = CountDownLatch(1)
    val listener = RecordingListener(latch)
    val ws = connectWs(adminSessionId, listener)
    // when
    ws.sendText("""{"op":${AppOpCode.HEARTBEAT.code},"data":{}}""", true).join()
    val received = latch.await(3, TimeUnit.SECONDS)
    // then
    received shouldBe true
    listener.messages.first() shouldContain """"op":${AppOpCode.HEARTBEAT.code}"""
  }

  @Test
  fun `send FORBIDDEN opcode when user lacks required permission for doorbell mode set`() {
    // given
    val latch = CountDownLatch(1)
    val listener = RecordingListener(latch)
    val ws = connectWs(viewerSessionId, listener)
    // when
    ws.sendText(
      """{"op":${AppOpCode.DOORBELL_MODE_SET.code},"data":{"mode":"SILENT"}}""",
      true,
    ).join()
    val received = latch.await(3, TimeUnit.SECONDS)
    // then
    received shouldBe true
    listener.messages.first() shouldContain """"op":${AppOpCode.FORBIDDEN.code}"""
  }

  @Test
  fun `broadcast reaches only sessions with required permission`() {
    // given
    val adminLatch = CountDownLatch(1)
    val viewerLatch = CountDownLatch(1)
    val adminListener = RecordingListener(adminLatch)
    val viewerListener = RecordingListener(viewerLatch)

    val adminWs = connectWs(adminSessionId, adminListener)
    connectWs(viewerSessionId, viewerListener)
    // when
    adminWs.sendText(
      """{"op":${AppOpCode.DOORBELL_MODE_SET.code},"data":{"mode":"AWAY"}}""",
      true,
    ).join()
    val adminReceived = adminLatch.await(3, TimeUnit.SECONDS)
    val viewerReceived = viewerLatch.await(300, TimeUnit.MILLISECONDS)
    // then
    adminReceived shouldBe true
    viewerReceived shouldBe false
    adminListener.messages.first() shouldContain """"op":${AppOpCode.DOORBELL_MODE_SET.code}"""
    viewerListener.messages.isEmpty() shouldBe true
  }

  @Test
  fun `keep session alive on malformed payload and unknown opcode`() {
    // given
    val latch = CountDownLatch(1)
    val listener = RecordingListener(latch)
    val ws = connectWs(adminSessionId, listener)
    // when
    ws.sendText("{broken-json", true).join()
    ws.sendText("""{"op":"not-an-int"}""", true).join()
    ws.sendText("""{"op":999999,"data":[1,2,3]}""", true).join()
    ws.sendText("""{"op":${AppOpCode.HEARTBEAT.code},"data":{}}""", true).join()
    val received = latch.await(3, TimeUnit.SECONDS)
    // then
    received shouldBe true
    listener.messages.last() shouldContain """"op":${AppOpCode.HEARTBEAT.code}"""
  }

  @Test
  fun `unregister session after socket closes`() {
    // given
    val listener = RecordingListener(CountDownLatch(1))
    val ws = connectWs(adminSessionId, listener)
    val sizeBeforeClose = wsSessionRegistry.size
    // when
    ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").join()
    Thread.sleep(200)
    // then
    sizeBeforeClose shouldBe 1
    wsSessionRegistry.size shouldBe 0
  }

  private fun connectWs(sessionId: String, listener: WebSocket.Listener): WebSocket {
    val wsUri = URI.create("ws://localhost:$port/v1")
    return client.newWebSocketBuilder()
      .header(SID_HEADER_NAME, sessionId)
      .buildAsync(wsUri, listener)
      .get(5, TimeUnit.SECONDS)
      .also { openSockets += it }
  }

  private fun assertHandshakeUnauthorized(error: Throwable?) {
    val rootError = error.shouldNotBeNull()
    val handshakeError = generateSequence(rootError) { it.cause }
      .filterIsInstance<WebSocketHandshakeException>()
      .firstOrNull()
      .shouldNotBeNull()
    handshakeError.response.statusCode() shouldBe 401
  }
}

private class RecordingListener(private val messageLatch: CountDownLatch) : WebSocket.Listener {
  val messages = mutableListOf<String>()
  private val textBuffer = StringBuilder()

  override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
    textBuffer.append(data)
    if (last) {
      messages += textBuffer.toString()
      textBuffer.clear()
      messageLatch.countDown()
    }
    webSocket.request(1)
    return CompletableFuture.completedFuture(null)
  }

  override fun onError(webSocket: WebSocket, error: Throwable) {
    messageLatch.countDown()
  }
}
