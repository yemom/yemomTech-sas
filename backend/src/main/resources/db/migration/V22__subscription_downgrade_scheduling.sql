-- =============================================================
-- V22: Subscription downgrade scheduling + concurrency control
--
-- Fixes defect: payment initialization could silently downgrade an
-- active paid subscription to a lower tier or to Free. Paid entitlements
-- must be preserved until an authorized effective date.
--
-- New semantics (see BillingService):
--   * A paid active subscription cannot be silently downgraded at
--     payment initialization. Lower-tier / Free targets on an active
--     paid plan are SCHEDULED for current_period_end; entitlements are
--     preserved until the scheduled change is applied.
--   * Scheduled changes can be cancelled before they take effect.
--   * optimistic-lock `version` protects concurrent subscription writes.
-- Previously applied migrations are NOT modified.
-- =============================================================

ALTER TABLE organization_subscriptions
    ADD COLUMN IF NOT EXISTS scheduled_plan_id UUID REFERENCES subscription_plans (id);

ALTER TABLE organization_subscriptions
    ADD COLUMN IF NOT EXISTS scheduled_change_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE organization_subscriptions
    ADD COLUMN IF NOT EXISTS scheduled_change_type VARCHAR(40);

ALTER TABLE organization_subscriptions
    ADD COLUMN IF NOT EXISTS scheduled_change_requested_by UUID;

ALTER TABLE organization_subscriptions
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

CREATE INDEX IF NOT EXISTS idx_org_subscriptions_scheduled_change
    ON organization_subscriptions (scheduled_change_at)
    WHERE scheduled_plan_id IS NOT NULL AND scheduled_change_at IS NOT NULL;
