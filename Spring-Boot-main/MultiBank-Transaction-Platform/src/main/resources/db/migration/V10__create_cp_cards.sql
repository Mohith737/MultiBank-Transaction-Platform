CREATE TABLE IF NOT EXISTS cp_cards (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id),
    bank_partner_id UUID NOT NULL REFERENCES cp_bank_partners(id),
    stripe_payment_method_id_encrypted TEXT NOT NULL,
    stripe_payment_method_id_hash VARCHAR(128) NOT NULL UNIQUE,
    card_fingerprint_encrypted TEXT,
    card_fingerprint_hash VARCHAR(128),
    card_brand VARCHAR(30),
    last4 VARCHAR(4) NOT NULL,
    exp_month INTEGER NOT NULL,
    exp_year INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_cards_user_status_created
    ON cp_cards(user_id, status, created_at);

CREATE INDEX IF NOT EXISTS idx_cp_cards_bank_partner_status
    ON cp_cards(bank_partner_id, status);
