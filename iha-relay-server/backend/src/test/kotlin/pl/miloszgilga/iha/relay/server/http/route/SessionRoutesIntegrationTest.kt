package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.EndpointGroup
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.seedUser
import pl.miloszgilga.iha.relay.server.http.BaseHttpIntegrationTest
import pl.miloszgilga.iha.relay.server.http.CLIENT_KIND_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.service.AuthServiceImpl
import pl.miloszgilga.iha.relay.server.service.SessionServiceImpl
import java.net.http.HttpRequest
import java.net.http.HttpResponse

internal class SessionRoutesIntegrationTest : BaseHttpIntegrationTest() {
  private val adminPassword: String
    get() = generatedAdminPassword ?: error("Admin password was not generated during setup")

  private val authService by lazy {
    AuthServiceImpl(
      passwordManager = passwordManager,
      permissionMatcher = permissionManager,
      userRepository = userRepository,
      sessionRepository = sessionRepository,
      activationTokenRepository = activationTokenRepository,
      authenticator = authenticator,
      transactionRunner = transactionRunner,
    )
  }

  private val sessionService by lazy {
    SessionServiceImpl(sessionRepository = sessionRepository)
  }

  override fun seedFixtures() {
    userRepository.seedUser(
      details = UserDetails(
        id = 1L,
        username = "admin",
        isActive = true,
        permissionsMask = Permission.ADMIN.bit,
        isSystemAccount = true,
      ),
      hasDefaultPassword = true,
    )
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "operator",
        isActive = true,
        permissionsMask = Permission.RELAY_PANEL_ACCESS.bit or Permission.ENV_STATUS_READ.bit,
        isSystemAccount = false,
      ),
      rawPassword = "OperatorPassword123",
      hasDefaultPassword = false,
    )
  }

  override fun createRoutes(): RouteRegistrar = RouteRegistrar {
    EndpointGroup {
      AuthRoutes(authService, permissionManager, sessionAuth).register().addEndpoints()
      SessionRoutes(sessionAuth, sessionService, wsSessionRegistry).register().addEndpoints()
    }
  }

  @Test
  fun `list active sessions returns current session first and preserves userAgent`() {
    // given
    val firstSession = login(username = "admin", password = adminPassword, userAgent = "Mozilla/5.0 FirstClient")
    val secondSession = login(username = "admin", password = adminPassword, userAgent = "Mozilla/5.0 SecondClient")

    // when
    val response = client.send(
      getRequest("/api/v1/sessions", secondSession),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 200
    response.body() shouldContain """"currentSessionId":"$secondSession""""
    response.body() shouldContain firstSession
    response.body() shouldContain "Mozilla/5.0 FirstClient"
    response.body() shouldContain "Mozilla/5.0 SecondClient"
    sessionRepository.getActiveSessionsByUserId(1L) shouldHaveSize 2
  }

  @Test
  fun `revoke single session removes target session and keeps current session active`() {
    // given
    val sessionToRevoke = login(username = "admin", password = adminPassword)
    val currentSession = login(username = "admin", password = adminPassword)

    // when
    val response = client.send(
      deleteRequest("/api/v1/sessions/$sessionToRevoke", currentSession),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 204
    sessionRepository.getSession(sessionToRevoke) shouldBe null
    sessionRepository.getSession(currentSession)?.username shouldBe "admin"
  }

  @Test
  fun `revoking current session via sessionId endpoint is rejected`() {
    // given
    val currentSession = login(username = "admin", password = adminPassword)

    // when
    val response = client.send(
      deleteRequest("/api/v1/sessions/$currentSession", currentSession),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 403
    response.body() shouldContain "cannot_revoke_current_session"
    sessionRepository.getSession(currentSession)?.username shouldBe "admin"
  }

  @Test
  fun `revoking another user's session returns 404 or service error without deleting it`() {
    // given
    val adminSession = login(username = "admin", password = adminPassword)
    val operatorSession = login(username = "operator", password = "OperatorPassword123")

    // when
    val response = client.send(
      deleteRequest("/api/v1/sessions/$operatorSession", adminSession),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldNotBe 204
    sessionRepository.getSession(operatorSession)?.username shouldBe "operator"
  }

  @Test
  fun `revoke other sessions deletes all sessions except current and returns revokedCount`() {
    // given
    val oldSessionA = login(username = "admin", password = adminPassword)
    val oldSessionB = login(username = "admin", password = adminPassword)
    val currentSession = login(username = "admin", password = adminPassword)

    // when
    val response = client.send(
      deleteRequest("/api/v1/sessions/others", currentSession),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 200
    response.body() shouldContain """"revokedCount":2"""
    sessionRepository.getSession(oldSessionA) shouldBe null
    sessionRepository.getSession(oldSessionB) shouldBe null
    sessionRepository.getSession(currentSession)?.username shouldBe "admin"
    sessionRepository.getActiveSessionsByUserId(1L) shouldHaveSize 1
  }

  @Test
  fun `sessions endpoints reject unauthenticated requests with 401`() {
    // when
    val response = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/sessions"))
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 401
    response.body() shouldContain ApiErrorCode.SESSION_INVALID.name
  }

  private fun login(username: String, password: String, userAgent: String? = null): String {
    val body = jsonMapper.writeValueAsString(
      mapOf(
        "username" to username,
        "password" to password,
      ),
    )
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .header(CLIENT_KIND_HEADER_NAME, "RELAY_PANEL")
      .apply {
        if (userAgent != null) {
          header("User-Agent", userAgent)
        }
      }
      .POST(HttpRequest.BodyPublishers.ofString(body))
      .build()
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    response.statusCode() shouldBe 200
    return extractSessionId(response.body())
  }

  private fun getRequest(path: String, sessionId: String): HttpRequest =
    HttpRequest.newBuilder()
      .uri(uri(path))
      .header(SID_HEADER_NAME, sessionId)
      .GET()
      .build()

  private fun deleteRequest(path: String, sessionId: String): HttpRequest =
    HttpRequest.newBuilder()
      .uri(uri(path))
      .header(SID_HEADER_NAME, sessionId)
      .DELETE()
      .build()
}
