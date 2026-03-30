CREATE TABLE IF NOT EXISTS cp_user_roles (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES cp_users(id) ON DELETE CASCADE,
    role_name VARCHAR(50) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_user_roles_user_role
    ON cp_user_roles(user_id, role_name);

CREATE INDEX IF NOT EXISTS idx_cp_user_roles_role
    ON cp_user_roles(role_name);
