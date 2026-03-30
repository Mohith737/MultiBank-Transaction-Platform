CREATE TABLE IF NOT EXISTS cp_reward_rules (
    id UUID PRIMARY KEY,
    card_tier VARCHAR(20) NOT NULL,
    mcc VARCHAR(10) NOT NULL,
    points_per_unit NUMERIC(10,4) NOT NULL,
    min_amount NUMERIC(18,2) NOT NULL DEFAULT 0,
    max_cap_points INTEGER,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    priority INTEGER NOT NULL DEFAULT 100,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_reward_rules_tier_mcc_active_priority
    ON cp_reward_rules(card_tier, mcc, active, priority);

CREATE INDEX IF NOT EXISTS idx_cp_reward_rules_active
    ON cp_reward_rules(active);

INSERT INTO cp_reward_rules (id, card_tier, mcc, points_per_unit, min_amount, max_cap_points, active, priority)
VALUES
    ('10000000-0000-0000-0000-000000000001', 'CLASSIC', '*', 1.0000, 0, NULL, TRUE, 100),
    ('10000000-0000-0000-0000-000000000002', 'GOLD', '*', 1.2500, 0, NULL, TRUE, 100),
    ('10000000-0000-0000-0000-000000000003', 'PLATINUM', '*', 1.5000, 0, NULL, TRUE, 100),
    ('10000000-0000-0000-0000-000000000004', 'CLASSIC', '5411', 2.0000, 0, NULL, TRUE, 10),
    ('10000000-0000-0000-0000-000000000005', 'GOLD', '5411', 2.5000, 0, NULL, TRUE, 10),
    ('10000000-0000-0000-0000-000000000006', 'PLATINUM', '5411', 3.0000, 0, NULL, TRUE, 10)
ON CONFLICT DO NOTHING;
