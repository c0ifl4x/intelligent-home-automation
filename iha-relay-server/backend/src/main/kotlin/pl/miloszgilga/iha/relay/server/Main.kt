package pl.miloszgilga.iha.relay.server

import org.slf4j.bridge.SLF4JBridgeHandler
import pl.miloszgilga.iha.relay.server.bootstrap.LifecycleManager
import pl.miloszgilga.iha.relay.server.config.AppConfig
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
import pl.miloszgilga.iha.relay.server.db.core.repository.ActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiActivationTokenRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiPairedDeviceRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiSessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.JdbiUserRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.PairedDeviceRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.SessionRepository
import pl.miloszgilga.iha.relay.server.db.core.repository.UserRepository
import pl.miloszgilga.iha.relay.server.db.metrics.DuckDbConnectionPool
import pl.miloszgilga.iha.relay.server.db.metrics.EnvMetricBatchWriter
import pl.miloszgilga.iha.relay.server.http.HttpService
import pl.miloszgilga.iha.relay.server.http.HttpSessionAuth
import pl.miloszgilga.iha.relay.server.http.route.AuthRoutes
import pl.miloszgilga.iha.relay.server.http.route.DashboardRoutes
import pl.miloszgilga.iha.relay.server.http.route.ServerInfoRoutes
import pl.miloszgilga.iha.relay.server.http.route.SessionRoutes
import pl.miloszgilga.iha.relay.server.http.route.SettingsRoutes
import pl.miloszgilga.iha.relay.server.http.route.UserRoutes
import pl.miloszgilga.iha.relay.server.http.ws.DoorbellModeSetHandler
import pl.miloszgilga.iha.relay.server.http.ws.DoorbellRingHandler
import pl.miloszgilga.iha.relay.server.http.ws.HeartbeatHandler
import pl.miloszgilga.iha.relay.server.http.ws.WsAuthenticator
import pl.miloszgilga.iha.relay.server.http.ws.WsSessionRegistry
import pl.miloszgilga.iha.relay.server.mqtt.MqttConnectionHandler
import pl.miloszgilga.iha.relay.server.mqtt.MqttDoorbellOnRingEventHandler
import pl.miloszgilga.iha.relay.server.mqtt.MqttEnvStatusHandler
import pl.miloszgilga.iha.relay.server.mqtt.MqttOnDoorbellClientRingHandler
import pl.miloszgilga.iha.relay.server.mqtt.MqttOnDoorbellModeSetHandler
import pl.miloszgilga.iha.relay.server.mqtt.MqttService
import pl.miloszgilga.iha.relay.server.net.MdnsService
import pl.miloszgilga.iha.relay.server.net.MdnsServiceDefinition
import pl.miloszgilga.iha.relay.server.net.NetworkProvider
import pl.miloszgilga.iha.relay.server.security.ExpiredSessionRemoval
import pl.miloszgilga.iha.relay.server.security.PasswordManager
import pl.miloszgilga.iha.relay.server.security.Permission
import pl.miloszgilga.iha.relay.server.security.SessionAuthenticator
import pl.miloszgilga.iha.relay.server.security.defaultCleanupInterval
import pl.miloszgilga.iha.relay.server.security.permissionManagerOf
import pl.miloszgilga.iha.relay.server.service.AuthServiceImpl
import pl.miloszgilga.iha.relay.server.service.SessionServiceImpl
import pl.miloszgilga.iha.relay.server.service.SettingsServiceImpl
import pl.miloszgilga.iha.relay.server.service.UserServiceImpl
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

fun main() {
  SLF4JBridgeHandler.removeHandlersForRootLogger()
  SLF4JBridgeHandler.install()

  val config = AppConfig.load()

  LifecycleManager.runSafely {
    val permissionManager = permissionManagerOf<Permission>()

    val corePool = SQLiteConnectionPool(
      dbPath = config.coreDbPath,
      readPoolSize = config.coreDb.readPoolSize,
      migrationLocation = "classpath:db/migration/core",
    ).startManaged()

    val metricsPool = DuckDbConnectionPool(
      dbPath = config.metricsDbPath,
      maximumPoolSize = config.metricsDb.maximumPoolSize,
      memoryLimit = config.metricsDb.memoryLimit,
      migrationLocation = "classpath:db/migration/metrics",
    ).startManaged()

    val sessionRepository: SessionRepository = JdbiSessionRepository(corePool)
    val activationTokenRepository: ActivationTokenRepository = JdbiActivationTokenRepository(corePool)
    val userRepository: UserRepository = JdbiUserRepository(corePool)
    val pairedDeviceRepository: PairedDeviceRepository = JdbiPairedDeviceRepository(corePool)

    val passwordManager = PasswordManager(
      userRepository = userRepository,
      username = config.systemAccount.username,
      passwordLength = config.systemAccount.passwordLength,
    ).startManaged()

    ExpiredSessionRemoval(
      sessionRepository = sessionRepository,
      interval = defaultCleanupInterval(config.http.session.ttlSec.seconds)
    ).startManaged()

    val envMetricsWriter = EnvMetricBatchWriter(
      duckDbPool = metricsPool,
      batchSize = config.metricsDb.batchWriter.size,
      flushInterval = config.metricsDb.batchWriter.flushIntervalMillis.milliseconds,
    ).startManaged()

    val wsSessionRegistry = WsSessionRegistry(permissionManager)

    val mqttService = MqttService(
      port = config.mqtt.port,
      brokerClientId = config.mdns.mqtt.name,
      connectionCallback = MqttConnectionHandler(),
      messageHandlers = setOf(
        MqttDoorbellOnRingEventHandler(wsSessionRegistry),
        MqttEnvStatusHandler(wsSessionRegistry, envMetricsWriter),
        MqttOnDoorbellClientRingHandler(wsSessionRegistry),
        MqttOnDoorbellModeSetHandler(wsSessionRegistry),
      )
    ).startManaged()

    val sessionAuthenticator = SessionAuthenticator(
      sessionRepository = sessionRepository,
      permissionManager = permissionManager,
    )
    val sessionAuth = HttpSessionAuth(
      authenticator = sessionAuthenticator,
      permissionManager = permissionManager,
      sessionTtlSec = config.http.session.ttlSec,
    )
    HttpService(
      port = config.http.port,
      wsAuthenticator = WsAuthenticator(authenticator = sessionAuthenticator),
      wsSessionRegistry = wsSessionRegistry,
      permissionManager = permissionManager,
      wsMessageHandlers = setOf(
        DoorbellModeSetHandler(mqttService, wsSessionRegistry),
        DoorbellRingHandler(mqttService, wsSessionRegistry),
        HeartbeatHandler(wsSessionRegistry),
      ),
      enableOpenApi = config.http.openApi.enabled,
      routes = listOf(
        DashboardRoutes(
          mdnsServiceName = config.mdns.mqtt.name,
          sessionAuth = sessionAuth,
        ),
        ServerInfoRoutes(),
        AuthRoutes(
          authService = AuthServiceImpl(
            passwordManager = passwordManager,
            permissionMatcher = permissionManager,
            userRepository = userRepository,
            sessionRepository = sessionRepository,
            activationTokenRepository = activationTokenRepository,
            authenticator = sessionAuthenticator,
            transactionRunner = corePool,
          ),
          permissionManager = permissionManager,
          sessionAuth = sessionAuth,
        ),
        SessionRoutes(
          sessionService = SessionServiceImpl(sessionRepository),
          sessionAuth = sessionAuth,
          wsSessionRegistry = wsSessionRegistry,
        ),
        UserRoutes(
          userService = UserServiceImpl(
            userRepository = userRepository,
            activationTokenRepository = activationTokenRepository,
            permissionManager = permissionManager,
            transactionRunner = corePool,
            activationTtl = config.http.newAccountConfig.timeToActivateSec.seconds,
          ),
          sessionAuth = sessionAuth,
          wsSessionRegistry = wsSessionRegistry,
        ),
        SettingsRoutes(
          settingsService = SettingsServiceImpl(userRepository),
          sessionAuth = sessionAuth,
        )
      ),
    ).startManaged()

    MdnsService(
      address = NetworkProvider.lanInetAddress,
      MdnsServiceDefinition(
        type = "_mqtt._tcp.local.",
        scheme = "mqtt",
        port = config.mqtt.port,
        name = config.mdns.mqtt.name,
        description = config.mdns.mqtt.description,
      ),
    ).startManaged()
  }
}
