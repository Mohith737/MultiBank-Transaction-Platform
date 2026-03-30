CREATE TABLE IF NOT EXISTS cp_spending_limits (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    currency VARCHAR(3) NOT NULL,
    per_transaction_limit NUMERIC(18,2) NOT NULL,
    daily_limit NUMERIC(18,2) NOT NULL,
    monthly_limit NUMERIC(18,2) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    CONSTRAINT chk_cp_spending_limits_non_negative CHECK (
        per_transaction_limit >= 0
        AND daily_limit >= 0
        AND monthly_limit >= 0
    )
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_spending_limits_user_currency
    ON cp_spending_limits(user_id, currency);

CREATE INDEX IF NOT EXISTS idx_cp_spending_limits_user
    ON cp_spending_limits(user_id);
