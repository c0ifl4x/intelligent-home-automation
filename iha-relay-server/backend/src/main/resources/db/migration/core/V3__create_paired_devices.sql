CREATE TABLE IF NOT EXISTS _paired_devices
(
  mac TEXT PRIMARY KEY NOT NULL,
  secret BLOB NOT NULL,
  paired_at_utc BIGINT NOT NULL
);
