package pl.miloszgilga.iha.relay.server.db.metrics

import org.duckdb.DuckDBAppender
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal data class EnvMetricRecord(
  val deviceMac: String,
  val temperature: Float,
  val recordedAtUtc: Long,
)

internal class EnvMetricBatchWriter(
  duckDbPool: DuckDbConnectionPool,
  batchSize: Int = 60,
  flushInterval: Duration = 5000.milliseconds,
) : DuckDbBatchWriter<EnvMetricRecord>(
  duckDbPool = duckDbPool,
  tableName = "_env_metrics",
  batchSize = batchSize,
  flushInterval = flushInterval,
) {
  override fun appendRow(appender: DuckDBAppender, record: EnvMetricRecord) {
    appender.apply {
      append(record.deviceMac)
      append(record.temperature)
      append(record.recordedAtUtc)
    }
  }
}
