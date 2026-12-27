package pl.miloszgilga.iha.relay.server.http.route

import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenPurpose
import pl.miloszgilga.iha.relay.server.db.core.repository.UserDetails
import pl.miloszgilga.iha.relay.server.db.core.repository.seedUser
import pl.miloszgilga.iha.relay.server.http.BaseHttpIntegrationTest
import pl.miloszgilga.iha.relay.server.http.CLIENT_KIND_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.RouteRegistrar
import pl.miloszgilga.iha.relay.server.http.SID_HEADER_NAME
import pl.miloszgilga.iha.relay.server.http.exception.ApiErrorCode
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.hashActivationToken
import pl.miloszgilga.iha.relay.server.service.AuthServiceImpl
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant

internal class AuthRoutesIntegrationTest : BaseHttpIntegrationTest() {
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
    AuthRoutes(authService, permissionManager, sessionAuth).register()
  }

  @Test
  fun `login returns 200 with single session cookie and logout invalidates it`() {
    // given
    val loginRequest = postJson(
      path = "/api/v1/auth/login",
      body = mapOf(
        "username" to "admin",
        "password" to adminPassword,
      ),
    )
    // when
    val loginResponse = client.send(loginRequest, HttpResponse.BodyHandlers.ofString())
    // then
    loginResponse.statusCode() shouldBe 200
    loginResponse.body() shouldContain SID_HEADER_NAME
    loginResponse.headers().allValues("set-cookie") shouldHaveSize 1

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
  fun `login with RELAY_PANEL header rejects client-only user with 403`() {
    // given
    val password = "ClientPassword123"
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "client_only",
        isActive = true,
        permissionsMask = Permission.ENV_STATUS_READ.bit,
        isSystemAccount = false,
      ),
      rawPassword = password,
      hasDefaultPassword = false,
    )
    val request = postJson(
      path = "/api/v1/auth/login",
      body = mapOf(
        "username" to "client_only",
        "password" to password,
      ),
      clientKind = "RELAY_PANEL",
    )
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 403
    sessionRepository.getActiveSessionsByUserId(2L) shouldBe emptyList()
  }

  @Test
  fun `login returns 400 on malformed json body`() {
    // given
    val request = postJson("/api/v1/auth/login", "{broken")
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 400
    response.body() shouldContain ApiErrorCode.INVALID_BODY.name
  }

  @Test
  fun `login returns 401 on invalid credentials`() {
    // given
    val request = postJson(
      path = "/api/v1/auth/login",
      body = mapOf(
        "username" to "admin",
        "password" to "wrong",
      ),
    )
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

  @Test
  fun `change password returns 400 with PASSWORD_TOO_WEAK when new password does not meet policy`() {
    // given
    val loginResponse = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    loginResponse.statusCode() shouldBe 200
    val sessionId = extractSessionId(loginResponse.body())
    // when
    val response = client.send(
      postJson(
        path = "/api/v1/auth/password",
        body = mapOf(
          "currentPassword" to adminPassword,
          "newPassword" to "weak",
          "repeatNewPassword" to "weak",
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 400
    response.body() shouldContain ApiErrorCode.PASSWORD_TOO_WEAK.name
    userRepository.userHasDefaultPassword("admin") shouldBe true
  }

  @Test
  fun `change password returns 400 with PASSWORD_MISMATCH when passwords differ`() {
    // given
    val loginResponse = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    loginResponse.statusCode() shouldBe 200
    val sessionId = extractSessionId(loginResponse.body())
    // when
    val response = client.send(
      postJson(
        path = "/api/v1/auth/password",
        body = mapOf(
          "currentPassword" to adminPassword,
          "newPassword" to "NewPassword123",
          "repeatNewPassword" to "OtherPassword123",
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    response.statusCode() shouldBe 400
    response.body() shouldContain ApiErrorCode.PASSWORD_MISMATCH.name
    userRepository.userHasDefaultPassword("admin") shouldBe true
  }

  @Test
  fun `onboarding flow requires password change, rejects same password, and clears default flag`() {
    // given - admin seeded with default_password = true in fixtures
    val loginResponse = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    loginResponse.statusCode() shouldBe 200
    loginResponse.body() shouldContain """"mustChangePassword":true"""
    val sessionId = extractSessionId(loginResponse.body())

    // when - try to set the same password as current
    val samePasswordResponse = client.send(
      postJson(
        path = "/api/v1/auth/password",
        body = mapOf(
          "currentPassword" to adminPassword,
          "newPassword" to adminPassword,
          "repeatNewPassword" to adminPassword,
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    samePasswordResponse.statusCode() shouldBe 400
    samePasswordResponse.body() shouldContain "same_as_current"

    // when - change to a strong new password
    val changeResponse = client.send(
      postJson(
        path = "/api/v1/auth/password",
        body = mapOf(
          "currentPassword" to adminPassword,
          "newPassword" to "NewPassword123",
          "repeatNewPassword" to "NewPassword123",
        ),
        sessionId = sessionId,
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    changeResponse.statusCode() shouldBe 204
    userRepository.userHasDefaultPassword("admin") shouldBe false

    val statusResponse = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/auth/password/status"))
        .header(SID_HEADER_NAME, sessionId)
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    statusResponse.statusCode() shouldBe 200
    statusResponse.body() shouldContain """"mustChangePassword":false"""

    val meResponse = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/auth/me"))
        .header(SID_HEADER_NAME, sessionId)
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    meResponse.statusCode() shouldBe 200
    meResponse.body() shouldContain """"authenticated":true"""
    meResponse.body() shouldContain """"panelAccess":true"""
    meResponse.body() shouldContain """"permissions":["${Permission.ADMIN.name}"]"""
    meResponse.body() shouldContain """"allowedPatterns":["/**"]"""
    meResponse.body() shouldNotContain ":null"

    // when - old password must fail, new password must succeed with mustChangePassword = false
    val oldPasswordLogin = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    oldPasswordLogin.statusCode() shouldBe 401

    val newPasswordLogin = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to "NewPassword123",
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    newPasswordLogin.statusCode() shouldBe 200
    newPasswordLogin.body() shouldContain """"mustChangePassword":false"""
  }

  @Test
  fun `password status returns false when default password check is omitted`() {
    // given
    userRepository.setDoNotCheckPassword(userId = 1L, doNotCheckPassword = true)
    val loginResponse = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "admin",
          "password" to adminPassword,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    val sessionId = extractSessionId(loginResponse.body())

    // when
    val statusResponse = client.send(
      HttpRequest.newBuilder()
        .uri(uri("/api/v1/auth/password/status"))
        .header(SID_HEADER_NAME, sessionId)
        .GET()
        .build(),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    statusResponse.statusCode() shouldBe 200
    statusResponse.body() shouldContain """"mustChangePassword":false"""
  }

  @Test
  fun `me returns unauthenticated contract without session`() {
    // given
    val request = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/me"))
      .GET()
      .build()
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())
    // then
    response.statusCode() shouldBe 200
    response.body() shouldContain """"authenticated":false"""
    response.body() shouldContain """"panelAccess":false"""
    response.body() shouldContain """"permissions":[]"""
    response.body() shouldContain """"allowedPatterns":[]"""
  }

  @Test
  fun `me returns filtered permissions, access matrix and route patterns for non-admin user`() {
    // given
    val mask = permissionManager.generateMask(
      listOf(
        Permission.RELAY_PANEL_ACCESS.name,
        Permission.ENV_STATUS_READ.name,
        Permission.MANAGE_USERS_WRITE.name,
        Permission.DOORBELL_WRITE.name,
      ),
    )
    val password = "UserPassword123"
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "operator",
        isActive = true,
        permissionsMask = mask,
        isSystemAccount = false,
      ),
      rawPassword = password,
      hasDefaultPassword = false,
    )
    val loginResponse = client.send(
      postJson(
        path = "/api/v1/auth/login",
        body = mapOf(
          "username" to "operator",
          "password" to password,
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    loginResponse.statusCode() shouldBe 200
    val sessionId = extractSessionId(loginResponse.body())
    val meRequest = HttpRequest.newBuilder()
      .uri(uri("/api/v1/auth/me"))
      .header(SID_HEADER_NAME, sessionId)
      .GET()
      .build()
    // when
    val meResponse = client.send(meRequest, HttpResponse.BodyHandlers.ofString())
    // then
    meResponse.statusCode() shouldBe 200
    meResponse.body() shouldContain """"authenticated":true"""
    meResponse.body() shouldContain """"panelAccess":true"""
    meResponse.body() shouldContain
      """"permissions":["RELAY_PANEL_ACCESS","ENV_STATUS_READ","DOORBELL_WRITE","MANAGE_USERS_WRITE"]"""
    meResponse.body() shouldContain """"allowedPatterns":["/","/event-logs/**","/users/**","/settings/**","/account/**"]"""
    meResponse.body() shouldContain """"env_status":{"read":true"""
    meResponse.body() shouldContain """"doorbell":{"write":true}"""
    meResponse.body() shouldContain """"users":{"read":true,"write":true}"""
    meResponse.body() shouldNotContain ":null"
  }

  @Test
  fun `activate account consumes single-use token and sets password`() {
    // given - create user via UserServiceImpl or seed token in DB
    val token = "test-activation-token"
    val now = Instant.now()
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "invited",
        isActive = true,
        permissionsMask = Permission.ENV_STATUS_READ.bit,
        isSystemAccount = false,
      ),
      rawPassword = "!pending-activation:seed",
      hasDefaultPassword = true,
    )
    activationTokenRepository.createToken(
      userId = 2L,
      tokenHash = hashActivationToken(token),
      purpose = ActivationTokenPurpose.CREATE_ACCOUNT,
      expiresAtUtc = now.plusSeconds(3600).toEpochMilli(),
      createdAtUtc = now.toEpochMilli(),
    )
    // when - activate with new password
    val activateResponse = client.send(
      postJson(
        path = "/api/v1/auth/activate",
        body = mapOf(
          "token" to token,
          "newPassword" to "ActivatedPass123",
          "repeatNewPassword" to "ActivatedPass123",
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    // then
    activateResponse.statusCode() shouldBe 200
    activateResponse.body() shouldContain """"mustChangePassword":false"""
    userRepository.userHasDefaultPassword("invited") shouldBe false

    // when - reusing the same token must fail
    val replayResponse = client.send(
      postJson(
        path = "/api/v1/auth/activate",
        body = mapOf(
          "token" to token,
          "newPassword" to "AnotherPass123",
          "repeatNewPassword" to "AnotherPass123",
        ),
      ),
      HttpResponse.BodyHandlers.ofString(),
    )
    replayResponse.statusCode() shouldBe 401
  }

  @Test
  fun `login with RELAY_PANEL header rejects client-only user with 403 and creates no session`() {
    // given
    val password = "ClientOnlyPassword123"
    userRepository.seedUser(
      details = UserDetails(
        id = 2L,
        username = "client_only",
        isActive = true,
        permissionsMask = Permission.ENV_STATUS_READ.bit,
        isSystemAccount = false,
      ),
      rawPassword = password,
      hasDefaultPassword = false,
    )
    val request = postJson(
      path = "/api/v1/auth/login",
      body = mapOf(
        "username" to "client_only",
        "password" to password,
      ),
      clientKind = "RELAY_PANEL",
    )
    // when
    val response = client.send(request, HttpResponse.BodyHandlers.ofString())

    // then
    response.statusCode() shouldBe 403
    response.body() shouldContain ApiErrorCode.FORBIDDEN.name
    response.headers().allValues("set-cookie") shouldBe emptyList()
    sessionRepository.getActiveSessionsByUserId(2L) shouldBe emptyList()
  }

  private fun postJson(
    path: String,
    body: Any,
    sessionId: String? = null,
    clientKind: String? = if (path == "/api/v1/auth/login") "RELAY_PANEL" else null,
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
      .POST(HttpRequest.BodyPublishers.ofString(json))
      .build()
  }
}
