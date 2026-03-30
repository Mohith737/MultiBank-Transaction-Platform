CREATE TABLE IF NOT EXISTS cp_refresh_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_refresh_tokens_user_id
    ON cp_refresh_tokens(user_id);

CREATE INDEX IF NOT EXISTS idx_cp_refresh_tokens_expires_at
    ON cp_refresh_tokens(expires_at);
