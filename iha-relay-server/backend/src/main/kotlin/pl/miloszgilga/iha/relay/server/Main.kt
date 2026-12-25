package pl.miloszgilga.iha.relay.server

import org.slf4j.bridge.SLF4JBridgeHandler
import pl.miloszgilga.iha.relay.server.bootstrap.LifecycleManager
import pl.miloszgilga.iha.relay.server.db.core.SQLiteConnectionPool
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
import pl.miloszgilga.iha.relay.server.http.SessionAuthenticator
import pl.miloszgilga.iha.relay.server.http.route.AuthRoutes
import pl.miloszgilga.iha.relay.server.http.route.DashboardRoutes
import pl.miloszgilga.iha.relay.server.http.route.ServerInfoRoutes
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
import pl.miloszgilga.iha.relay.server.security.permissionManagerOf
import pl.miloszgilga.iha.relay.server.service.AuthServiceImpl
import pl.miloszgilga.iha.relay.server.service.SettingsServiceImpl
import pl.miloszgilga.iha.relay.server.service.UserServiceImpl

fun main() {
  SLF4JBridgeHandler.removeHandlersForRootLogger()
  SLF4JBridgeHandler.install()

  LifecycleManager.runSafely {
    val permissionManager = permissionManagerOf<Permission>()

    val corePool = SQLiteConnectionPool(
      dbPath = "db/core.db",
      readPoolSize = 4,
      migrationLocation = "classpath:db/migration/core",
    ).startManaged()

    val metricsPool = DuckDbConnectionPool(
      dbPath = "db/metrics.db",
      maximumPoolSize = 4,
      memoryLimit = "512mb",
      migrationLocation = "classpath:db/migration/metrics",
    ).startManaged()

    val sessionRepository: SessionRepository = JdbiSessionRepository(corePool)
    val userRepository: UserRepository = JdbiUserRepository(corePool)
    val pairedDeviceRepository: PairedDeviceRepository = JdbiPairedDeviceRepository(corePool)

    val passwordManager = PasswordManager(
      userRepository = userRepository,
      username = "admin"
    ).startManaged()

    ExpiredSessionRemoval(sessionRepository).startManaged()

    val envMetricsWriter = EnvMetricBatchWriter(metricsPool).startManaged()

    val wsSessionRegistry = WsSessionRegistry(permissionManager)

    val mqttService = MqttService(
      port = 1883,
      brokerClientId = "HomeAutomationRelayMqttBroker",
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
      sessionTtlSec = 6000,
    )
    HttpService(
      port = 8080,
      wsAuthenticator = WsAuthenticator(authenticator = sessionAuthenticator),
      wsSessionRegistry = wsSessionRegistry,
      permissionManager = permissionManager,
      wsMessageHandlers = setOf(
        DoorbellModeSetHandler(mqttService, wsSessionRegistry),
        DoorbellRingHandler(mqttService, wsSessionRegistry),
        HeartbeatHandler(wsSessionRegistry),
      ),
      routes = listOf(
        DashboardRoutes(
          mdnsServiceName = "HomeAutomationRelayMqttBroker",
          sessionAuth = sessionAuth,
        ),
        ServerInfoRoutes(),
        AuthRoutes(
          authService = AuthServiceImpl(passwordManager, userRepository, sessionRepository, sessionAuthenticator),
          permissionManager = permissionManager,
          sessionAuth = sessionAuth,
        ),
        UserRoutes(
          userService = UserServiceImpl(userRepository, permissionManager),
          sessionAuth = sessionAuth,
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
        port = 1883,
        name = "HomeAutomationRelayMqttBroker",
        description = "Intelligent home automation MQTT broker",
      ),
    ).startManaged()
  }
}
