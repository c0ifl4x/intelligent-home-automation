CREATE TABLE IF NOT EXISTS _env_metrics
(
  device_mac VARCHAR NOT NULL,
  temperature FLOAT NOT NULL,
  recorded_at_utc BIGINT NOT NULL
);
