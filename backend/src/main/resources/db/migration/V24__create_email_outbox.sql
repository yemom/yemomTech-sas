-- =============================================================
-- V24: Transactional Email Outbox
-- Ensures email delivery is durable, idempotent, and retried with
-- exponential backoff + dead-lettering across restarts.
-- =============================================================

CREATE TABLE email_outbox (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  UUID REFERENCES organizations(id) ON DELETE SET NULL,
    event_type       VARCHAR(64)  NOT NULL,
    recipient        VARCHAR(255) NOT NULL,
    subject          VARCHAR(255) NOT NULL,
    template_id      VARCHAR(64)  NOT NULL,
    body_html        TEXT         NOT NULL,
    status           VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    attempt_count    INT          NOT NULL DEFAULT 0,
    max_attempts     INT          NOT NULL DEFAULT 5,
    next_retry_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    locked_at        TIMESTAMPTZ,
    last_error       TEXT,
    idempotency_key  VARCHAR(128) NOT NULL UNIQUE,
    sent_at          TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_email_outbox_status CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED', 'DEAD_LETTER'))
);

CREATE INDEX idx_email_outbox_poll ON email_outbox(status, next_retry_at)
    WHERE status IN ('PENDING', 'FAILED');
CREATE INDEX idx_email_outbox_stale ON email_outbox(locked_at)
    WHERE status = 'PROCESSING';
CREATE INDEX idx_email_outbox_org ON email_outbox(organization_id, created_at DESC)
    WHERE organization_id IS NOT NULL;
