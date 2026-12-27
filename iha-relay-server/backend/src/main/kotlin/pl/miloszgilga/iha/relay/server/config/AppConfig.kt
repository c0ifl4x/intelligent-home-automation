package pl.miloszgilga.iha.relay.server.config

import io.github.oshai.kotlinlogging.KotlinLogging
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.nio.file.Files
import java.nio.file.Path
import kotlin.properties.ReadOnlyProperty

private val log = KotlinLogging.logger {}

internal data class AppConfig(
  val dbsDirectory: String = defaultDbsDirectory,
  val coreDb: CoreDbConfig = CoreDbConfig(),
  val metricsDb: MetricsDbConfig = MetricsDbConfig(),
  val systemAccount: SystemAccountConfig = SystemAccountConfig(),
  val mqtt: MqttConfig = MqttConfig(),
  val mdns: MdnsConfig = MdnsConfig(),
  val http: HttpConfig = HttpConfig(),
) {
  val coreDbPath: String get() = Path.of(dbsDirectory, coreDb.path).toString()
  val metricsDbPath: String get() = Path.of(dbsDirectory, metricsDb.path).toString()

  companion object {
    private const val DEFAULT_FILE_NAME = "server.yml"

    fun load(
      filePath: Path = Path.of(DEFAULT_FILE_NAME),
      env: Map<String, String> = System.getenv(),
    ): AppConfig {
      val flatYaml = flatten(loadYamlRoot(filePath))
      return ConfigValues(ConfigResolver(flatYaml, env)).toAppConfig()
    }

    private fun loadYamlRoot(filePath: Path): Map<*, *> {
      val yaml = Yaml(SafeConstructor(LoaderOptions()))
      val stream = when {
        Files.isRegularFile(filePath) -> Files.newInputStream(filePath)
        else -> AppConfig::class.java.classLoader.getResourceAsStream(DEFAULT_FILE_NAME)
      } ?: run {
        log.info { "Config file: $filePath not found, using defaults and env" }
        return emptyMap<Any, Any>()
      }
      return stream.bufferedReader().use { reader ->
        runCatching { yaml.load<Any>(reader) as? Map<*, *> }
          .getOrElse { ex ->
            log.warn(ex) { "Failed to parse YAML config, using defaults and env" }
            null
          }
          .orEmpty()
      }
    }

    private fun flatten(node: Map<*, *>, prefix: String = ""): Map<String, String> = buildMap {
      for ((rawKey, value) in node) {
        val key = rawKey?.toString()?.takeIf { it.isNotBlank() } ?: continue
        val path = if (prefix.isEmpty()) key else "$prefix.$key"
        when (value) {
          is Map<*, *> -> putAll(flatten(value, path))
          null -> Unit
          else -> put(path, value.toString())
        }
      }
    }
  }
}

private class ConfigResolver(private val flatYaml: Map<String, String>, private val env: Map<String, String>) {
  fun raw(key: ConfigKey): String? = env[key.name]?.takeIf { it.isNotBlank() }
    ?: flatYaml[key.yamlPath]?.takeIf { it.isNotBlank() }
}

private inline fun <reified V : Any> ConfigResolver.property(
  key: ConfigKey,
  default: V,
): ReadOnlyProperty<Any?, V> = ReadOnlyProperty { _, prop ->
  val raw = raw(key) ?: return@ReadOnlyProperty default
  parseValue(raw, default, key, prop.name)
}

private inline fun <reified V : Any> parseValue(
  raw: String,
  default: V,
  key: ConfigKey,
  propName: String,
): V {
  val parsed: Any? = when (V::class) {
    String::class -> raw
    Int::class -> raw.toIntOrNull()
    Long::class -> raw.toLongOrNull()
    Boolean::class -> raw.lowercase().toBooleanStrictOrNull()
    else -> error("Unsupported config property type: ${V::class.qualifiedName}")
  }
  if (parsed is V) {
    return parsed
  }
  log.warn { "Invalid ${V::class.simpleName} for: ${key.name} ($propName): $raw, using default $default" }
  return default
}

private class ConfigValues(resolver: ConfigResolver, defaults: AppConfig = AppConfig()) {
  val dbsDirectory: String by resolver.property(ConfigKey.DBS_DIRECTORY, defaults.dbsDirectory)
  val coreDbPath: String by resolver.property(ConfigKey.CORE_DB_PATH, defaults.coreDb.path)
  val coreDbReadPoolSize: Int by resolver.property(ConfigKey.CORE_DB_READ_POOL_SIZE, defaults.coreDb.readPoolSize)
  val metricsDbPath: String by resolver.property(ConfigKey.METRICS_DB_PATH, defaults.metricsDb.path)
  val metricsDbMaxPoolSize: Int by resolver.property(
    ConfigKey.METRICS_DB_MAXIMUM_POOL_SIZE,
    defaults.metricsDb.maximumPoolSize,
  )
  val metricsDbMemoryLimit: String by resolver.property(
    ConfigKey.METRICS_DB_MEMORY_LIMIT,
    defaults.metricsDb.memoryLimit,
  )
  val batchSize: Int by resolver.property(ConfigKey.METRICS_DB_BATCH_WRITER_SIZE, defaults.metricsDb.batchWriter.size)
  val batchFlushMillis: Long by resolver.property(
    ConfigKey.METRICS_DB_BATCH_WRITER_FLUSH_INTERVAL_MILLIS,
    defaults.metricsDb.batchWriter.flushIntervalMillis,
  )
  val adminUsername: String by resolver.property(ConfigKey.SYSTEM_ACCOUNT_USERNAME, defaults.systemAccount.username)
  val adminPasswordLength: Int by resolver.property(
    ConfigKey.SYSTEM_ACCOUNT_PASSWORD_LENGTH,
    defaults.systemAccount.passwordLength,
  )
  val mqttPort: Int by resolver.property(ConfigKey.MQTT_PORT, defaults.mqtt.port)
  val mDnsName: String by resolver.property(ConfigKey.MDNS_MQTT_NAME, defaults.mdns.mqtt.name)
  val mDnsDescription: String by resolver.property(ConfigKey.MDNS_MQTT_DESCRIPTION, defaults.mdns.mqtt.description)
  val httpPort: Int by resolver.property(ConfigKey.HTTP_PORT, defaults.http.port)
  val sessionTtlSec: Long by resolver.property(ConfigKey.HTTP_SESSION_TTL_SEC, defaults.http.session.ttlSec)
  val newAccountTimeToActivateSec: Long by resolver.property(
    ConfigKey.HTTP_NEW_ACCOUNT_CONFIG_TIME_TO_ACTIVATE_SEC,
    defaults.http.newAccountConfig.timeToActivateSec,
  )
  val openApiEnabled: Boolean by resolver.property(
    ConfigKey.HTTP_OPEN_API_ENABLED,
    defaults.http.openApi.enabled,
  )

  fun toAppConfig(): AppConfig = AppConfig(
    dbsDirectory = dbsDirectory,
    coreDb = CoreDbConfig(path = coreDbPath, readPoolSize = coreDbReadPoolSize),
    metricsDb = MetricsDbConfig(
      path = metricsDbPath,
      maximumPoolSize = metricsDbMaxPoolSize,
      memoryLimit = metricsDbMemoryLimit,
      batchWriter = BatchWriterConfig(size = batchSize, flushIntervalMillis = batchFlushMillis),
    ),
    systemAccount = SystemAccountConfig(username = adminUsername, passwordLength = adminPasswordLength),
    mqtt = MqttConfig(port = mqttPort),
    mdns = MdnsConfig(mqtt = MdnsMqttConfig(name = mDnsName, description = mDnsDescription)),
    http = HttpConfig(
      port = httpPort,
      session = SessionConfig(ttlSec = sessionTtlSec),
      newAccountConfig = NewAccountConfig(timeToActivateSec = newAccountTimeToActivateSec),
      openApi = OpenApiConfig(enabled = openApiEnabled),
    ),
  )
}
