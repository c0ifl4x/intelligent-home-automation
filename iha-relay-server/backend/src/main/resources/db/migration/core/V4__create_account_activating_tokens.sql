CREATE TABLE IF NOT EXISTS _account_activation_tokens
(
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL REFERENCES _users(id) ON DELETE CASCADE,
  token_hash TEXT NOT NULL UNIQUE,
  purpose TEXT NOT NULL, -- 'CREATE_ACCOUNT' | 'REVOKE_PASSWORD'
  expires_at_utc INTEGER NOT NULL,
  used_at_utc INTEGER NULL,
  created_at_utc INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_activation_tokens_user_id
  ON _account_activation_tokens(user_id);

CREATE INDEX IF NOT EXISTS idx_activation_tokens_expires
  ON _account_activation_tokens(expires_at_utc);
