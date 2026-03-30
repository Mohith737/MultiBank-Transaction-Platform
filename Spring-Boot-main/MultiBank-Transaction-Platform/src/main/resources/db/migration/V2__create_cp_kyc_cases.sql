CREATE TABLE IF NOT EXISTS cp_kyc_cases (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id),
    provider_ref_id VARCHAR(100) UNIQUE,
    status VARCHAR(20) NOT NULL,
    risk_score INTEGER,
    failure_reason VARCHAR(255),
    submitted_at TIMESTAMPTZ,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_cp_kyc_cases_user_id ON cp_kyc_cases(user_id);
