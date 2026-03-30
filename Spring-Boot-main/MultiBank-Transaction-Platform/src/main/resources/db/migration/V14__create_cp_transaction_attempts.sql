CREATE TABLE IF NOT EXISTS cp_transaction_attempts (
    id UUID PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES cp_transactions(id),
    attempt_no INTEGER NOT NULL,
    decision_snapshot JSONB,
    stripe_request_id VARCHAR(120),
    stripe_status VARCHAR(40),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cp_transaction_attempt_unique_no UNIQUE (transaction_id, attempt_no)
);

CREATE INDEX IF NOT EXISTS idx_cp_transaction_attempts_transaction_created
    ON cp_transaction_attempts(transaction_id, created_at DESC);
