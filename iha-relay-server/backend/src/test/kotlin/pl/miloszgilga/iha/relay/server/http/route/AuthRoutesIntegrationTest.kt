package pl.miloszgilga.iha.relay.server.http.route

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.http.BaseHttpIntegrationTest
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.security.Permission
import java.net.http.HttpRequest
import java.net.http.HttpResponse

internal class AuthRoutesIntegrationTest : BaseHttpIntegrationTest() {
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
    )
  }

  override fun createRoutes(): RouteRegistrar = RouteRegistrar {
    AuthRoutes(passwordManager, userRepository, sessionRepository, sessionAuth).register()
  }

  @Test
  fun `login returns 200 with session id and logout invalidates it`() {
    // given
    val loginRequest = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString("""{"username":"admin","password":"secret"}"""))
      .build()
    // when
    val loginResponse = client.send(loginRequest, HttpResponse.BodyHandlers.ofString())
    // then
    loginResponse.statusCode() shouldBe 200
    loginResponse.body() shouldContain SID_HEADER_NAME

    val sessionId = extractSessionId(loginResponse.body())
    val logoutRequest = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/logout"))
      .header(SID_HEADER_NAME, sessionId)
      .DELETE()
      .build()
    val logoutResponse = client.send(logoutRequest, HttpResponse.BodyHandlers.ofString())
    logoutResponse.statusCode() shouldBe 204
    sessionRepository.getSession(sessionId) shouldBe null
  }

  @Test
  fun `login returns 400 on malformed json body`() {
    // given
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString("{broken"))
      .build()
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 400
    response.body() shouldContain ApiErrorCode.INVALID_BODY.name
  }

  @Test
  fun `login returns 401 on invalid credentials`() {
    // given
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/login"))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString("""{"username":"admin","password":"wrong"}"""))
      .build()
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 401
    response.body() shouldContain ApiErrorCode.INVALID_CREDENTIALS.name
  }

  @Test
  fun `logout returns 401 without session token`() {
    // given
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/logout"))
      .DELETE()
      .build()
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 401
    response.body() shouldContain ApiErrorCode.SESSION_INVALID.name
  }
}
