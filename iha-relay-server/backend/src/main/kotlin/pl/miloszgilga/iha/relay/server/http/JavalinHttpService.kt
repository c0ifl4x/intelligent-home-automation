package pl.miloszgilga.iha.relay.server.http

import io.github.oshai.kotlinlogging.KotlinLogging
import io.javalin.Javalin
import io.javalin.apibuilder.EndpointGroup
import io.javalin.config.JavalinConfig
import io.javalin.http.staticfiles.Location
import io.javalin.json.JsonMapper
import io.javalin.openapi.OpenApiInfo
import io.javalin.openapi.plugin.OpenApiPlugin
import io.javalin.openapi.plugin.swagger.SwaggerPlugin
import org.eclipse.jetty.util.thread.QueuedThreadPool
import pl.miloszgilga.iha.relay.server.bootstrap.ComponentLifecycle
import pl.miloszgilga.iha.relay.server.bootstrap.CriticalException
import pl.miloszgilga.iha.relay.server.http.exception.HttpExceptionHandlers
import pl.miloszgilga.iha.relay.server.http.ws.JavalinWsConfig
import pl.miloszgilga.iha.relay.server.http.ws.WsAuthenticator
import pl.miloszgilga.iha.relay.server.http.ws.WsMessageHandler
import pl.miloszgilga.iha.relay.server.http.ws.WsRouter
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.http.ws.registerAuthenticatedWebSocket
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.PermissionManager
import tools.jackson.databind.ObjectMapper
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.lang.reflect.Type
import java.time.Duration
import java.util.concurrent.Executors

private val log = KotlinLogging.logger {}

private class Jackson3JsonMapper(private val objectMapper: ObjectMapper = jacksonObjectMapper()) : JsonMapper {
  override fun toJsonString(obj: Any, type: Type): String = objectMapper.writeValueAsString(obj)

  override fun <T : Any> fromJsonString(json: String, targetType: Type): T {
    val value: T = objectMapper.readValue(json, objectMapper.typeFactory.constructType(targetType))
    if (value is Validatable) {
      value.validate()
    }
    return value
  }
}

private fun JavalinConfig.configureOpenApiAndSwagger() {
  registerPlugin(
    OpenApiPlugin { pluginConfig ->
      pluginConfig.documentationPath = "/openapi"
      pluginConfig.withDefinitionConfiguration { _, definition ->
        definition
          .openApiVersion("3.1.0")
          .info { info: OpenApiInfo ->
            info.title("Relay Server API").version("dev")
          }
          .withApiKeyAuth(
            name = "SessionHeaderAuth",
            apiKeyName = SID_HEADER_NAME,
          )
          .withGlobalSecurity("SessionHeaderAuth")
      }
    },
  )
  registerPlugin(SwaggerPlugin())
}

internal fun interface RouteRegistrar {
  fun register(): EndpointGroup
}

internal class HttpService(
  private val port: Int,
  private val wsAuthenticator: WsAuthenticator,
  private val wsSessionRegistry: WsSessionRegistry,
  private val permissionManager: PermissionManager<Permission>,
  private val wsMessageHandlers: Set<WsMessageHandler> = emptySet(),
  private val routes: List<RouteRegistrar> = emptyList(),
  private val spaClasspathDir: String = "webapp",
  private val enableOpenApi: Boolean = false,
  private val objectMapper: ObjectMapper = jacksonObjectMapper(),
) : ComponentLifecycle {

  private val exceptionHandlers = HttpExceptionHandlers()
  private var app: Javalin? = null

  override fun init() {
    log.info { "HTTP server starting on port $port..." }
    try {
      val wsConfig = buildWsConfig()
      val javalin = Javalin.create { config ->
        configureJsonAndStartup(config)
        if (enableOpenApi) {
          log.info { "OpenAPI and Swagger are enabled" }
          config.configureOpenApiAndSwagger()
        } else {
          log.info { "OpenAPI and Swagger are disabled" }
        }
        configureJetty(config)
        configureStaticFiles(config)
        exceptionHandlers.register(config)
        configureRoutes(config, wsConfig)
      }
      javalin.start(port)
      app = javalin
      log.info { "HTTP server is up and running" }
    } catch (ex: Exception) {
      throw CriticalException(ex.message, ex)
    }
  }

  override fun close() {
    val current = app ?: return
    current.stop()
    app = null
    log.info { "HTTP server was successfully closed" }
  }

  private fun buildWsConfig(): JavalinWsConfig {
    val wsRouter = WsRouter(wsSessionRegistry, permissionManager, objectMapper).apply {
      wsMessageHandlers.forEach(::registerHandler)
    }
    return JavalinWsConfig(
      wsAuthenticator = wsAuthenticator,
      wsRouter = wsRouter,
      wsSessionRegistry = wsSessionRegistry,
      permissionManager = permissionManager,
    )
  }

  private fun configureJsonAndStartup(config: JavalinConfig) {
    config.jsonMapper(Jackson3JsonMapper(objectMapper))
    config.startup.showJavalinBanner = false
  }

  private fun configureJetty(config: JavalinConfig) {
    val threadPool = QueuedThreadPool().apply {
      name = "javalin-vt"
      virtualThreadsExecutor = Executors.newVirtualThreadPerTaskExecutor()
    }
    config.jetty.port = port
    config.jetty.threadPool = threadPool
    config.jetty.modifyServer { server ->
      server.stopTimeout = 5_000L
    }
    config.jetty.modifyWebSocketServletFactory { factory ->
      factory.idleTimeout = Duration.ofMinutes(10)
      factory.maxTextMessageSize = 128L * 1024L
    }
  }

  private fun configureStaticFiles(config: JavalinConfig) {
    val resourcePath = spaClasspathDir.trimStart('/')
    val resourceUrl = javaClass.classLoader.getResource(resourcePath)
    if (resourceUrl == null) {
      log.warn { "Static resource directory '$resourcePath' not found on classpath, skipping SPA setup" }
      return
    }
    config.staticFiles.add { staticFiles ->
      staticFiles.hostedPath = "/"
      staticFiles.directory = resourcePath
      staticFiles.location = Location.CLASSPATH
      staticFiles.precompressMaxSize = -1
    }
    config.spaRoot.addFile("/", "$resourcePath/index.html", Location.CLASSPATH)
  }

  private fun configureRoutes(config: JavalinConfig, wsConfig: JavalinWsConfig) {
    config.routes.apiBuilder {
      registerAuthenticatedWebSocket(
        routes = config.routes,
        path = "/v1",
        wsAuthenticator = wsAuthenticator,
        wsConfig = wsConfig,
      )
      routes.forEach { registrar ->
        log.debug { "Registering routes from ${registrar::class.simpleName}" }
        registrar.register().addEndpoints()
      }
    }
  }
}
