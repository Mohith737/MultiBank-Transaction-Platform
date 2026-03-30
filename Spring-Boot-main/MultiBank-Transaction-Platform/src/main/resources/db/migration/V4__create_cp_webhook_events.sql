CREATE TABLE IF NOT EXISTS cp_webhook_events (
    id BIGSERIAL PRIMARY KEY,
    source VARCHAR(50) NOT NULL,
    event_id VARCHAR(120) NOT NULL,
    payload_hash VARCHAR(128) NOT NULL,
    status VARCHAR(20) NOT NULL,
    error_message VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_cp_webhook_source_event
    ON cp_webhook_events(source, event_id);
