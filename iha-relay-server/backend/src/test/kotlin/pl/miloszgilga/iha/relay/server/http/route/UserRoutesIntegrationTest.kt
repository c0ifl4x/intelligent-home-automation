package pl.miloszgilga.iha.relay.server.http.route

import io.javalin.apibuilder.EndpointGroup
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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
import pl.miloszgilga.iha.relay.server.service.UserServiceImpl
import java.net.http.HttpRequest
import java.net.http.HttpResponse

internal class UserRoutesIntegrationTest : BaseHttpIntegrationTest() {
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

  private val userService by lazy {
    UserServiceImpl(
      userRepository = userRepository,
      activationTokenRepository = activationTokenRepository,
      permissionManager = permissionManager,
      transactionRunner = transactionRunner,
    )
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
      UserRoutes(userService, sessionAuth, wsSessionRegistry).register().addEndpoints()
    }
  }

  @Test
  fun `list users returns seeded admin and permission summary`() {
    // given
    val sessionId = loginAsAdmin()

    // when
    val response = client.send(
      getRequest("/api/v1/users", sessionId),
      HttpResponse.BodyHandlers.ofString(),
    )

    // then
    response.statusCode() shouldBe 200
    response.body() shouldContain """"username":"admin""""
    response.body() shouldContain """"permissions":"""
    response.body() shouldNotContain ":null"
  }

  @Test
  fun `create user returns 201 with activation token and allows activation + login`() {
    // given
    val sessionId = loginAsAdmin()

    // when
    val createResponse = client.send(
      postJson(
        path = "/api/v1/users",
        body = mapOf(
          "username" to "operator1",
          "isActive" to true,
          "privileges" to listOf(Permission.ENV_STATUS_READ.name),
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )

    // then
    createResponse.statusCode() shouldBe 201
    createResponse.body() shouldContain """"username":"operator1""""
    createResponse.body() shouldNotContain """"activationToken":null"""

    val activationToken = extractJsonField(createResponse.body(), "activationToken")
    val userId = extractId(createResponse.body())
    userRepository.getUserDetails(userId)?.username shouldBe "operator1"

    val activateResponse = client.send(
      postJson(
        path = "/api/v1/auth/activate",
        body = mapOf(
          "token" to activationToken,
          "newPassword" to "OperatorPass123",
          "repeatNewPassword" to "OperatorPass123",
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    activateResponse.statusCode() shouldBe 200
    activateResponse.body() shouldContain """"mustChangePassword":false"""
  }

  @Test
  fun `create user rejects duplicate username with 409`() {
    // given
    val sessionId = loginAsAdmin()

    // when
    val response = client.send(
      postJson(
        path = "/api/v1/users",
        body = mapOf(
          "username" to "admin",
          "isActive" to true,
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )

    // then
    response.statusCode() shouldBe 409
    response.body() shouldContain ApiErrorCode.USER_ALREADY_EXISTS.name
  }

  @Test
  fun `update privileges, account state, revoke password and delete non system user`() {
    // given
    val sessionId = loginAsAdmin()
    val createdId = createUser("viewer1", sessionId)

    // when - update privileges
    val privilegesResponse = client.send(
      putJson(
        path = "/api/v1/users/$createdId/privileges",
        body = mapOf(
          "privileges" to listOf(
            Permission.ENV_STATUS_READ.name,
            Permission.DOORBELL_WRITE.name,
          ),
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    privilegesResponse.statusCode() shouldBe 204

    // when - deactivate account
    val stateResponse = client.send(
      patchJson(
        path = "/api/v1/users/$createdId/state",
        body = mapOf("isActive" to false),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    stateResponse.statusCode() shouldBe 204
    userRepository.getUserDetails(createdId)?.isActive shouldBe false

    // when - revoke password
    val revokeResponse = client.send(
      postJson(
        path = "/api/v1/users/$createdId/revoke-password",
        body = emptyMap<String, Any>(),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    revokeResponse.statusCode() shouldBe 200
    revokeResponse.body() shouldContain """"mustChangePassword":true"""
    revokeResponse.body() shouldNotContain """"activationToken":null"""
    userRepository.userHasDefaultPassword("viewer1") shouldBe true

    // when - delete user
    val deleteResponse = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/users/$createdId"))
        .header(SID_HEADER_NAME, sessionId)
        .DELETE()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    deleteResponse.statusCode() shouldBe 204
    userRepository.getUserDetails(createdId) shouldBe null
  }

  @Test
  fun `deleting system account returns 403`() {
    // given
    val sessionId = loginAsAdmin()

    // when
    val response = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/users/1"))
        .header(SID_HEADER_NAME, sessionId)
        .DELETE()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 403
    userRepository.getUserDetails(1L)?.username shouldBe "admin"
  }

  @Test
  fun `invalid userId returns 400`() {
    // given
    val sessionId = loginAsAdmin()

    // when
    val response = client.send(
      getRequest("/api/v1/users/abc/privileges", sessionId),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 400
    response.body() shouldContain "must_be_positive_long"
  }

  @Test
  fun `users endpoints reject unauthenticated requests with 401`() {
    // when
    val response = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/users"))
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 401
    response.body() shouldContain ApiErrorCode.SESSION_INVALID.name
  }

  private fun loginAsAdmin(): String {
    val response = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
        clientKind = "RELAY_PANEL",
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    response.statusCode() shouldBe 200
    return extractSessionId(response.body())
  }

  private fun createUser(username: String, sessionId: String): Long {
    val response = client.send(
      postJson(
        path = "/api/v1/users",
        body = mapOf(
          "username" to username,
          "isActive" to true,
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    response.statusCode() shouldBe 201
    return extractId(response.body())
  }

  private fun getRequest(path: String, sessionId: String): HttpRequest =
    HttpRequest.newBuilder()
      .uri(uri(path))
      .header(SID_HEADER_NAME, sessionId)
      .GET()
      .build()

  private fun postJson(
    path: String,
    body: Any,
    sessionId: String? = null,
    clientKind: String? = null,
  ): HttpRequest = jsonRequest("POST", path, body, sessionId, clientKind)

  private fun putJson(path: String, body: Any, sessionId: String? = null): HttpRequest =
    jsonRequest("PUT", path, body, sessionId)

  private fun patchJson(path: String, body: Any, sessionId: String? = null): HttpRequest =
    jsonRequest("PATCH", path, body, sessionId)

  private fun jsonRequest(
    method: String,
    path: String,
    body: Any,
    sessionId: String?,
    clientKind: String? = null,
  ): HttpRequest {
    val json = when (body) {
      is String -> body
      else -> jsonMapper.writeValueAsString(body)
    }
    return HttpRequest.newBuilder()
      .uri(uri(path))
      .header("Content-Type", "application/json")
      .apply {
        if (clientKind != null) {
          header(CLIENT_KIND_HEADER_NAME, clientKind)
        }
        if (sessionId != null) {
          header(SID_HEADER_NAME, sessionId)
        }
      }
      .method(method, HttpRequest.BodyPublishers.ofString(json))
      .build()
  }

  private fun extractJsonField(body: String, field: String): String =
    Regex(""""$field"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
      ?: error("Missing $field in response: $body")

  private fun extractId(body: String): Long =
    Regex(""""id"\s*:\s*(\d+)""").find(body)?.groupValues?.get(1)?.toLong()
      ?: error("Missing numeric id in response: $body")
}
