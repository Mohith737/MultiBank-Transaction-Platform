CREATE TABLE IF NOT EXISTS cp_disputes (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    transaction_id UUID NOT NULL REFERENCES cp_transactions(id) ON DELETE CASCADE,
    stripe_dispute_id VARCHAR(100),
    stripe_charge_id VARCHAR(100),
    reason VARCHAR(50) NOT NULL,
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    status VARCHAR(40) NOT NULL,
    latest_stripe_status VARCHAR(40),
    opened_at TIMESTAMPTZ,
    submitted_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    resolution VARCHAR(20),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    CONSTRAINT chk_cp_disputes_amount_positive CHECK (amount > 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_disputes_stripe_dispute_id
    ON cp_disputes(stripe_dispute_id)
    WHERE stripe_dispute_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_cp_disputes_user_created
    ON cp_disputes(user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_cp_disputes_transaction
    ON cp_disputes(transaction_id);

CREATE INDEX IF NOT EXISTS idx_cp_disputes_status_created
    ON cp_disputes(status, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_disputes_active_transaction
    ON cp_disputes(transaction_id)
    WHERE status NOT IN ('WON', 'LOST', 'CLOSED');
