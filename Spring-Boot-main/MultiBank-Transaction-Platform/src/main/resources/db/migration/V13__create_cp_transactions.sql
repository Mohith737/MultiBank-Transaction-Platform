CREATE TABLE IF NOT EXISTS cp_transactions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id),
    card_id UUID NOT NULL REFERENCES cp_cards(id),
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    merchant_name VARCHAR(160) NOT NULL,
    merchant_mcc VARCHAR(4) NOT NULL,
    merchant_country VARCHAR(2) NOT NULL,
    status VARCHAR(40) NOT NULL,
    fraud_decision VARCHAR(20),
    fraud_reason_code VARCHAR(80),
    bank_partner_id UUID REFERENCES cp_bank_partners(id),
    routing_reason VARCHAR(120),
    stripe_payment_intent_id VARCHAR(100),
    failure_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_transactions_user_created
    ON cp_transactions(user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_cp_transactions_status_created
    ON cp_transactions(status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_cp_transactions_stripe_pi
    ON cp_transactions(stripe_payment_intent_id);
