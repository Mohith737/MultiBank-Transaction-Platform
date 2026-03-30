CREATE TABLE IF NOT EXISTS cp_statement_exports (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id),
    format VARCHAR(20) NOT NULL,
    filters_json JSONB NOT NULL,
    include_stripe_metadata BOOLEAN NOT NULL DEFAULT false,
    status VARCHAR(30) NOT NULL,
    failure_reason TEXT,
    file_uri TEXT,
    file_name VARCHAR(255),
    file_checksum VARCHAR(128),
    download_token_hash VARCHAR(128),
    download_token_expires_at TIMESTAMPTZ,
    requested_at TIMESTAMPTZ NOT NULL,
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_cp_statement_exports_user_requested
    ON cp_statement_exports(user_id, requested_at DESC);

CREATE INDEX IF NOT EXISTS idx_cp_statement_exports_status_requested
    ON cp_statement_exports(status, requested_at);

CREATE INDEX IF NOT EXISTS idx_cp_statement_exports_token_hash
    ON cp_statement_exports(download_token_hash);
