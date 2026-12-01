CREATE TABLE IF NOT EXISTS _sessions
(
  session_id TEXT PRIMARY KEY NOT NULL,
  expired_at_utc BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  FOREIGN KEY (user_id) REFERENCES _users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_sessions_expired_at ON _sessions(expired_at_utc);
