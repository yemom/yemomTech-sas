-- =============================================================
-- V23: Chapa transient-failure reconciliation
--
-- Temporary provider errors (timeout / HTTP 5xx / network / malformed
-- response) must NOT mark a payment definitively FAILED. Such payments
-- enter REQUIRES_RECONCILIATION and are retried/reconciled with bounded
-- attempts. VERIFYING marks an in-flight check. Applied migrations
-- (V1..V22) are NOT modified; PaymentStatus VARCHAR(30) holds new values.
-- =============================================================

ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS retry_count INTEGER NOT NULL DEFAULT 0;

ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS last_provider_status VARCHAR(64);

ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS last_reconciliation_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE payment_transactions
    ADD COLUMN IF NOT EXISTS next_retry_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX IF NOT EXISTS idx_payment_transactions_reconcile
    ON payment_transactions (status, next_retry_at)
    WHERE status IN ('REQUIRES_RECONCILIATION', 'PENDING', 'VERIFYING');
