CREATE TABLE IF NOT EXISTS cp_dispute_evidence (
    id UUID PRIMARY KEY,
    dispute_id UUID NOT NULL REFERENCES cp_disputes(id) ON DELETE CASCADE,
    product_description TEXT,
    customer_communication TEXT,
    refund_policy TEXT,
    shipping_tracking_number VARCHAR(120),
    uncategorized_text TEXT,
    submitted_to_stripe BOOLEAN NOT NULL DEFAULT FALSE,
    last_submitted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    CONSTRAINT uq_cp_dispute_evidence_dispute UNIQUE (dispute_id)
);

CREATE INDEX IF NOT EXISTS idx_cp_dispute_evidence_dispute
    ON cp_dispute_evidence(dispute_id);
