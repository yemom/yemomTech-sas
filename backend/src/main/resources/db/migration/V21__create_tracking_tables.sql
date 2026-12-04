-- =============================================================
-- V21: GTM Tracking Configuration and Conversion Events
-- =============================================================

-- ---- GTM / Tracking Configuration ----
CREATE TABLE tracking_configurations (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id        UUID NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    website_id             UUID REFERENCES websites(id) ON DELETE SET NULL,
    provider               VARCHAR(32)  NOT NULL DEFAULT 'GOOGLE_TAG_MANAGER',
    container_id           VARCHAR(50)  NOT NULL,            -- e.g. GTM-XXXXXXX
    environment_id         VARCHAR(50),                      -- optional GTM environment
    auth_token             VARCHAR(200),                     -- optional GTM env auth token (encrypted)
    installation_status    VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
    consent_required       BOOLEAN      NOT NULL DEFAULT FALSE,
    -- JSON: { "analytics": true, "marketing": false, ... }
    consent_configuration  JSONB,
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    last_validated_at      TIMESTAMPTZ,
    created_by             UUID         NOT NULL REFERENCES users(id),
    created_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at             TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_tracking_provider      CHECK (provider IN ('GOOGLE_TAG_MANAGER')),
    CONSTRAINT chk_tracking_inst_status   CHECK (installation_status IN ('PENDING','INSTALLED','VERIFIED','FAILED')),
    CONSTRAINT chk_gtm_container_id       CHECK (container_id ~ '^GTM-[A-Z0-9]{4,10}$'),
    CONSTRAINT uq_tracking_org_website    UNIQUE (organization_id, website_id, provider)
);

CREATE INDEX idx_tracking_org ON tracking_configurations(organization_id, enabled);
CREATE INDEX idx_tracking_website ON tracking_configurations(website_id) WHERE website_id IS NOT NULL;

-- ---- Conversion Events ----
CREATE TABLE tracking_events (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Deduplication: (event_id, organization_id) must be unique across all ingestion paths
    event_id          VARCHAR(128)    NOT NULL,
    organization_id   UUID            NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    website_id        UUID            REFERENCES websites(id) ON DELETE SET NULL,
    event_type        VARCHAR(64)     NOT NULL,  -- FORM_SUBMIT, PHONE_CLICK, WHATSAPP_CLICK, SIGNUP, PURCHASE, QUALIFIED_LEAD, PAGE_VIEW, CUSTOM
    event_name        VARCHAR(150),
    -- Attribution
    utm_source        VARCHAR(200),
    utm_medium        VARCHAR(200),
    utm_campaign      VARCHAR(200),
    utm_term          VARCHAR(200),
    utm_content       VARCHAR(200),
    referrer          TEXT,
    landing_page      TEXT,
    -- Monetary conversion value (ETB)
    value_etb         NUMERIC(15, 2),
    currency          VARCHAR(10)     DEFAULT 'ETB',
    -- CRM link (set when event creates or matches a lead)
    lead_id           UUID            REFERENCES crm_leads(id) ON DELETE SET NULL,
    campaign_id       UUID            REFERENCES marketing_campaigns(id) ON DELETE SET NULL,
    -- Visitor / session context
    client_id         VARCHAR(255),   -- GA4 client_id or anonymous id
    session_id        VARCHAR(255),
    user_agent        TEXT,
    ip_hash           VARCHAR(64),    -- SHA-256 of IP, never raw IP
    -- Raw payload (sanitised, no PII/secrets)
    metadata          JSONB,
    received_at       TIMESTAMPTZ     NOT NULL DEFAULT now(),
    CONSTRAINT uq_event_org UNIQUE (event_id, organization_id)
);

CREATE INDEX idx_events_org_type   ON tracking_events(organization_id, event_type, received_at DESC);
CREATE INDEX idx_events_website    ON tracking_events(website_id, received_at DESC) WHERE website_id IS NOT NULL;
CREATE INDEX idx_events_campaign   ON tracking_events(organization_id, campaign_id) WHERE campaign_id IS NOT NULL;
CREATE INDEX idx_events_lead       ON tracking_events(lead_id) WHERE lead_id IS NOT NULL;
CREATE INDEX idx_events_received   ON tracking_events(organization_id, received_at DESC);

-- ---- Visitor Attribution (first-touch / last-touch per visitor per org) ----
CREATE TABLE visitor_attributions (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id      UUID         NOT NULL REFERENCES organizations(id) ON DELETE CASCADE,
    client_id            VARCHAR(255) NOT NULL,  -- anonymous visitor id
    -- First-touch attribution
    first_utm_source     VARCHAR(200),
    first_utm_medium     VARCHAR(200),
    first_utm_campaign   VARCHAR(200),
    first_utm_term       VARCHAR(200),
    first_utm_content    VARCHAR(200),
    first_referrer       TEXT,
    first_landing_page   TEXT,
    first_seen_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- Last-touch attribution
    last_utm_source      VARCHAR(200),
    last_utm_medium      VARCHAR(200),
    last_utm_campaign    VARCHAR(200),
    last_utm_term        VARCHAR(200),
    last_utm_content     VARCHAR(200),
    last_referrer        TEXT,
    last_landing_page    TEXT,
    last_seen_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_visitor_org UNIQUE (organization_id, client_id)
);

CREATE INDEX idx_visitor_attr_org ON visitor_attributions(organization_id, last_seen_at DESC);
