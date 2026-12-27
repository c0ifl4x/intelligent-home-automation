package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.EndpointGroup
import io.kotest.matchers.shouldBe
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
import pl.miloszgilga.iha.relay.server.service.SettingsServiceImpl
import java.net.http.HttpRequest
import java.net.http.HttpResponse

internal class SettingsRoutesIntegrationTest : BaseHttpIntegrationTest() {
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

  private val settingsService by lazy {
    SettingsServiceImpl(userRepository = userRepository)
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
      rawPassword = "secret",
      hasDefaultPassword = true,
    )
  }

  override fun createRoutes(): RouteRegistrar = RouteRegistrar {
    EndpointGroup {
      AuthRoutes(authService, permissionManager, sessionAuth).register().addEndpoints()
      SettingsRoutes(settingsService, sessionAuth).register().addEndpoints()
    }
  }

  @Test
  fun `get and update account settings persists omitDefaultPasswordCheck`() {
    // given
    val sessionId = loginAsAdmin()

    // when - initial account settings
    val initialResponse = client.send(
      getRequest("/api/v1/settings/account", sessionId),
      HttpResponse.BodyHandlers.ofString(),
    )
    initialResponse.statusCode() shouldBe 200
    initialResponse.body() shouldContain """"omitDefaultPasswordCheck":false"""

    // when - enable omitDefaultPasswordCheck
    val updateResponse = client.send(
      postJson(
        path = "/api/v1/settings/account",
        body = mapOf("omitDefaultPasswordCheck" to true),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    updateResponse.statusCode() shouldBe 204

    // then - persisted in db and reflected in GET
    val updatedResponse = client.send(
      getRequest("/api/v1/settings/account", sessionId),
      HttpResponse.BodyHandlers.ofString(),
    )
    updatedResponse.statusCode() shouldBe 200
    updatedResponse.body() shouldContain """"omitDefaultPasswordCheck":true"""
    userRepository.getDoNotCheckPassword(1L) shouldBe true
  }

  @Test
  fun `get system settings returns 200 for authenticated user`() {
    // given
    val sessionId = loginAsAdmin()
    // when
    val response = client.send(
      getRequest("/api/v1/settings/system", sessionId),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 200
  }

  @Test
  fun `settings endpoints reject unauthenticated requests with 401`() {
    // when
    val response = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/settings/account"))
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 401
    response.body() shouldContain ApiErrorCode.SESSION_INVALID.name
  }

  private fun loginAsAdmin(): String {
    val body = jsonMapper.writeValueAsString(
      mapOf(
        "username" to "admin",
        "password" to adminPassword,
      ),
    )
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .header(CLIENT_KIND_HEADER_NAME, "RELAY_PANEL")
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

  private fun postJson(path: String, body: Any, sessionId: String): HttpRequest {
    val json = jsonMapper.writeValueAsString(body)
    return HttpRequest.newBuilder()
      .uri(uri(path))
      .header("Content-Type", "application/json")
      .header(SID_HEADER_NAME, sessionId)
      .POST(HttpRequest.BodyPublishers.ofString(json))
      .build()
  }
}
