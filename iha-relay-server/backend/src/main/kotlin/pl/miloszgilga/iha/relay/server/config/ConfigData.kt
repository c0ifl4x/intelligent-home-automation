package pl.miloszgilga.iha.relay.server.config

internal const val defaultDbsDirectory: String = "db"

internal data class BatchWriterConfig(
  val size: Int = 60,
  val flushIntervalMillis: Long = 5000L,
)

internal data class CoreDbConfig(
  val path: String = "core.db",
  val readPoolSize: Int = 4,
)

internal data class MetricsDbConfig(
  val path: String = "metrics.db",
  val maximumPoolSize: Int = 4,
  val memoryLimit: String = "512mb",
  val batchWriter: BatchWriterConfig = BatchWriterConfig(),
)

internal data class SystemAccountConfig(
  val username: String = "admin",
  val passwordLength: Int = 16,
)

internal data class MqttConfig(
  val port: Int = 1883,
)

internal data class MdnsMqttConfig(
  val name: String = "HomeAutomationRelayMqttBroker",
  val description: String = "Intelligent home automation MQTT broker",
)

internal data class MdnsConfig(
  val mqtt: MdnsMqttConfig = MdnsMqttConfig(),
)

internal data class SessionConfig(
  val ttlSec: Long = 6000L,
)

internal data class NewAccountConfig(
  val timeToActivateSec: Long = 3600L,
)

internal data class OpenApiConfig(
  val enabled: Boolean = false,
)

internal data class HttpConfig(
  val port: Int = 8080,
  val session: SessionConfig = SessionConfig(),
  val newAccountConfig: NewAccountConfig = NewAccountConfig(),
  val openApi: OpenApiConfig = OpenApiConfig(),
)

internal enum class ConfigKey(val yamlPath: String) {
  DBS_DIRECTORY("dbsDirectory"),
  CORE_DB_PATH("coreDb.path"),
  CORE_DB_READ_POOL_SIZE("coreDb.readPoolSize"),
  METRICS_DB_PATH("metricsDb.path"),
  METRICS_DB_MAXIMUM_POOL_SIZE("metricsDb.maximumPoolSize"),
  METRICS_DB_MEMORY_LIMIT("metricsDb.memoryLimit"),
  METRICS_DB_BATCH_WRITER_SIZE("metricsDb.batchWriter.size"),
  METRICS_DB_BATCH_WRITER_FLUSH_INTERVAL_MILLIS("metricsDb.batchWriter.flushIntervalMillis"),
  SYSTEM_ACCOUNT_USERNAME("systemAccount.username"),
  SYSTEM_ACCOUNT_PASSWORD_LENGTH("systemAccount.passwordLength"),
  MQTT_PORT("mqtt.port"),
  MDNS_MQTT_NAME("mDns.mqtt.name"),
  MDNS_MQTT_DESCRIPTION("mDns.mqtt.description"),
  HTTP_PORT("http.port"),
  HTTP_SESSION_TTL_SEC("http.session.ttlSec"),
  HTTP_NEW_ACCOUNT_CONFIG_TIME_TO_ACTIVATE_SEC("http.newAccountConfig.timeToActivateSec"),
  HTTP_OPEN_API_ENABLED("http.openApi.enabled"),
  ;
}
