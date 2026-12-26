ALTER TABLE _sessions
  ADD COLUMN created_at_utc INTEGER NOT NULL DEFAULT 0;

ALTER TABLE _sessions
  ADD COLUMN user_agent TEXT;

UPDATE _sessions
SET created_at_utc = CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)
WHERE created_at_utc = 0;
