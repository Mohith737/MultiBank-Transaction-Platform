CREATE TABLE IF NOT EXISTS cp_reward_redemptions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    checkout_reference VARCHAR(120) NOT NULL,
    points_requested INTEGER NOT NULL,
    points_applied INTEGER NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(255),
    idempotency_key VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    CONSTRAINT chk_cp_reward_redemptions_points_positive CHECK (points_requested > 0),
    CONSTRAINT chk_cp_reward_redemptions_points_applied_non_negative CHECK (points_applied >= 0)
);

CREATE INDEX IF NOT EXISTS idx_cp_reward_redemptions_user_created
    ON cp_reward_redemptions(user_id, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_reward_redemptions_user_idem
    ON cp_reward_redemptions(user_id, idempotency_key);
