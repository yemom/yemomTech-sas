-- =============================================================
-- V20: cms_connections & cms_sync_logs
-- Multi-tenant WordPress (and future CMS) integration storage.
--
-- Security & isolation rules:
--   * Every row is owned by an organization (organization_id).
--   * Credentials (WordPress Application Passwords) are encrypted
--     at rest with AES-256-GCM before persistence; never plaintext.
--   * cms_sync_logs records operational audit/sync events without
--     storing credentials, Authorization headers, or sensitive payloads.
-- =============================================================

CREATE TABLE cms_connections (
    id                   UUID                        PRIMARY KEY,
    organization_id      UUID                        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    website_id           UUID                        REFERENCES websites (id) ON DELETE SET NULL,
    provider             VARCHAR(32)                 NOT NULL,
    site_url             VARCHAR(2048)               NOT NULL,
    site_name            VARCHAR(255)                NOT NULL,
    username             VARCHAR(255)                NOT NULL,
    encrypted_credential TEXT                        NOT NULL,
    connection_status    VARCHAR(32)                 NOT NULL,
    remote_user_id       BIGINT,
    remote_user_name     VARCHAR(255),
    last_error_code      VARCHAR(64),
    last_error_message   VARCHAR(500),
    last_validated_at    TIMESTAMP WITH TIME ZONE,
    last_synced_at       TIMESTAMP WITH TIME ZONE,
    created_by           UUID                        REFERENCES users (id) ON DELETE SET NULL,
    updated_by           UUID                        REFERENCES users (id) ON DELETE SET NULL,
    created_at           TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at           TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cms_connections_org_provider_url UNIQUE (organization_id, provider, site_url),
    CONSTRAINT ck_cms_connections_provider CHECK (provider IN ('WORDPRESS')),
    CONSTRAINT ck_cms_connections_status CHECK (connection_status IN (
        'CONNECTED', 'INVALID_CREDENTIALS', 'UNREACHABLE', 'DISCONNECTED', 'ERROR'
    )),
    CONSTRAINT ck_cms_connections_site_url CHECK (site_url ~ '^https?://'),
    CONSTRAINT ck_cms_connections_username CHECK (length(trim(username)) > 0)
);

CREATE INDEX idx_cms_connections_org_status ON cms_connections (organization_id, connection_status);
CREATE INDEX idx_cms_connections_website ON cms_connections (website_id);

CREATE TABLE cms_sync_logs (
    id                      UUID                        PRIMARY KEY,
    connection_id           UUID                        NOT NULL REFERENCES cms_connections (id) ON DELETE CASCADE,
    organization_id         UUID                        NOT NULL REFERENCES organizations (id) ON DELETE CASCADE,
    operation               VARCHAR(64)                 NOT NULL,
    resource_type           VARCHAR(32)                 NOT NULL,
    remote_resource_id      VARCHAR(128),
    status                  VARCHAR(32)                 NOT NULL,
    error_code              VARCHAR(64),
    sanitized_error_message VARCHAR(500),
    executed_at             TIMESTAMP WITH TIME ZONE    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    executed_by             UUID                        REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_cms_sync_logs_operation CHECK (operation IN (
        'VALIDATE_CONNECTION', 'CONNECT', 'DISCONNECT',
        'LIST_POSTS', 'GET_POST', 'CREATE_POST', 'UPDATE_POST', 'PUBLISH_POST', 'DELETE_POST',
        'LIST_PAGES', 'GET_PAGE', 'CREATE_PAGE', 'UPDATE_PAGE', 'PUBLISH_PAGE', 'DELETE_PAGE',
        'SYNC'
    )),
    CONSTRAINT ck_cms_sync_logs_resource_type CHECK (resource_type IN ('CONNECTION', 'POST', 'PAGE')),
    CONSTRAINT ck_cms_sync_logs_status CHECK (status IN ('SUCCESS', 'FAILURE'))
);

CREATE INDEX idx_cms_sync_logs_conn_executed ON cms_sync_logs (connection_id, executed_at DESC);
CREATE INDEX idx_cms_sync_logs_org_executed ON cms_sync_logs (organization_id, executed_at DESC);
