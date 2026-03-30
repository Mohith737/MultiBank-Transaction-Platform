CREATE TABLE IF NOT EXISTS cp_reward_ledger (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    entry_type VARCHAR(20) NOT NULL,
    points_delta INTEGER NOT NULL,
    balance_after INTEGER NOT NULL,
    reference_type VARCHAR(40) NOT NULL,
    reference_id VARCHAR(100) NOT NULL,
    stripe_event_id VARCHAR(120),
    transaction_id UUID REFERENCES cp_transactions(id) ON DELETE SET NULL,
    description VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_cp_reward_ledger_user_created
    ON cp_reward_ledger(user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_cp_reward_ledger_transaction
    ON cp_reward_ledger(transaction_id);

CREATE INDEX IF NOT EXISTS idx_cp_reward_ledger_stripe_event
    ON cp_reward_ledger(stripe_event_id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_reward_ledger_earn_stripe_event
    ON cp_reward_ledger(stripe_event_id)
    WHERE entry_type = 'EARN' AND stripe_event_id IS NOT NULL;
