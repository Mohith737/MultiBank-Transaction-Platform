CREATE TABLE IF NOT EXISTS cp_dispute_status_history (
    id UUID PRIMARY KEY,
    dispute_id UUID NOT NULL REFERENCES cp_disputes(id) ON DELETE CASCADE,
    status VARCHAR(40) NOT NULL,
    source VARCHAR(30) NOT NULL,
    stripe_event_id VARCHAR(120),
    note VARCHAR(255),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_cp_dispute_status_history_dispute_occurred
    ON cp_dispute_status_history(dispute_id, occurred_at ASC);
