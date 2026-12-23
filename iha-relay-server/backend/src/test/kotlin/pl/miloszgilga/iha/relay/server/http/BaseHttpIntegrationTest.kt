package pl.miloszgilga.iha.relay.server.http

import io.javalin.apibuilder.EndpointGroup
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import pl.miloszgilga.iha.relay.server.db.core.repository.InMemorySessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.InMemoryUserRepository
import pl.miloszgilga.iha.relay.server.http.ws.WsAuthenticator
import pl.miloszgilga.iha.relay.server.http.ws.WsMessageHandler
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.permissionManagerOf
import tools.jackson.databind.json.JsonMapper
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient

internal abstract class BaseHttpIntegrationTest {
  protected var port: Int = 0
    private set

  protected var generatedAdminPassword: String? = null
    private set

  protected val permissionManager = permissionManagerOf<Permission>()
  protected val jsonMapper: JsonMapper = JsonMapper.builder().build()

  protected lateinit var userRepository: InMemoryUserRepository
  protected lateinit var sessionRepository: InMemorySessionRepository
  protected lateinit var passwordManager: PasswordManager
  protected lateinit var authenticator: SessionAuthenticator
  protected lateinit var sessionAuth: HttpSessionAuth
  protected lateinit var wsSessionRegistry: WsSessionRegistry
  protected lateinit var client: HttpClient

  private lateinit var httpService: HttpService

  protected open fun seedFixtures() {}
  protected open fun additionalRoutes(): List<RouteRegistrar> = emptyList()

  @BeforeEach
  fun startServer() {
    port = findFreePort()
    userRepository = InMemoryUserRepository()
    sessionRepository = InMemorySessionRepository(userRepository)
    passwordManager = PasswordManager(
      userRepository = userRepository,
      persistCredentials = false,
      onPasswordGenerated = { _, rawPassword -> generatedAdminPassword = rawPassword },
    )

    seedFixtures()
    passwordManager.init()

    authenticator = SessionAuthenticator(sessionRepository, permissionManager)
    sessionAuth = HttpSessionAuth(authenticator, permissionManager, sessionTtlSec = 300)
    wsSessionRegistry = WsSessionRegistry(permissionManager)

    httpService = HttpService(
      port = port,
      wsAuthenticator = WsAuthenticator(authenticator),
      wsSessionRegistry = wsSessionRegistry,
      permissionManager = permissionManager,
      wsMessageHandlers = wsMessageHandlers(),
      routes = listOf(RouteRegistrar { createRoutes().register() }) + additionalRoutes(),
      spaClasspathDir = "non-existent-webapp",
    ).apply { init() }

    client = HttpClient.newHttpClient()
  }

  @AfterEach
  fun tearDown() {
    httpService.runCatching { close() }
    wsSessionRegistry.runCatching { close() }
    passwordManager.runCatching { close() }
  }

  protected fun uri(path: String): URI = URI.create("http://localhost:$port$path")

  protected fun extractSessionId(body: String): String =
    Regex(""""sessionId"\s*:\s*"([^"]+)"""").find(body)?.groupValues?.get(1)
      ?: error("Missing sessionId in response: $body")

  protected open fun createRoutes(): RouteRegistrar = RouteRegistrar {
    EndpointGroup {}
  }

  protected open fun wsMessageHandlers(): Set<WsMessageHandler> = emptySet()

  private fun findFreePort(): Int = ServerSocket(0).use { it.localPort }
}
