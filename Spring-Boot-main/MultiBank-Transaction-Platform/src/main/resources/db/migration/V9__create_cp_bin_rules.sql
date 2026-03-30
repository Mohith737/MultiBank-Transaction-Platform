CREATE TABLE IF NOT EXISTS cp_bin_rules (
    id UUID PRIMARY KEY,
    bank_partner_id UUID NOT NULL REFERENCES cp_bank_partners(id),
    bin_prefix VARCHAR(8) NOT NULL,
    bin_length INTEGER NOT NULL,
    card_network VARCHAR(20),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    priority INTEGER NOT NULL DEFAULT 100,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_bin_rules_partner
    ON cp_bin_rules(bank_partner_id);

CREATE INDEX IF NOT EXISTS idx_cp_bin_rules_active_prefix
    ON cp_bin_rules(active, bin_prefix);
