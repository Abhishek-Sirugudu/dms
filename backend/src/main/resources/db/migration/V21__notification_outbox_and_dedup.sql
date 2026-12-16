ALTER TABLE notifications
    ADD COLUMN event_key VARCHAR(64);

CREATE UNIQUE INDEX IF NOT EXISTS ux_notifications_tenant_event_key
    ON notifications (tenant_id, event_key)
    WHERE event_key IS NOT NULL;

CREATE TABLE notification_outbox (
    id BIGSERIAL PRIMARY KEY,
    tenant_id BIGINT NOT NULL REFERENCES tenants(id),
    event_key VARCHAR(64) NOT NULL,
    type VARCHAR(100) NOT NULL,
    title VARCHAR(255) NOT NULL,
    message TEXT NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    published_at TIMESTAMPTZ,
    last_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (tenant_id, event_key)
);

CREATE INDEX IF NOT EXISTS idx_notification_outbox_pending
    ON notification_outbox (next_attempt_at)
    WHERE published_at IS NULL;
