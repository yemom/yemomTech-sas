# WordPress CMS Integration — YemomBizGrow

This document covers the WordPress CMS integration added in the `cms` module.
Organizations (agencies and businesses) can connect one or more real WordPress
websites, manage posts and pages, and publish content — all without leaving
YemomBizGrow.

---

## Table of Contents

1. [Architecture](#architecture)
2. [Security Design](#security-design)
3. [WordPress Prerequisites](#wordpress-prerequisites)
4. [Environment Variables](#environment-variables)
5. [API Reference](#api-reference)
6. [Permission Matrix](#permission-matrix)
7. [Running E2E Tests](#running-e2e-tests)
8. [Troubleshooting](#troubleshooting)

---

## Architecture

```
frontend (Next.js App Router)
  └─ /workspace/cms/**
       ├─ WordPressDashboardView   (list connections)
       ├─ WordPressContentList     (list posts / pages)
       └─ WordPressContentEditor   (create / edit / publish)

backend (Spring Boot modular monolith)
  └─ com.YemomBizGrow.cms
       ├─ entity/          CmsConnection, CmsSyncLog + enums
       ├─ repository/      JPA repositories
       ├─ client/          WordPressRestClient  (SSRF-safe, TCP-pinned)
       ├─ validation/      WordPressUrlValidator
       ├─ service/         WordPressConnectionService
       │                   WordPressContentService
       │                   WordPressSyncService
       ├─ dto/             request / response records
       ├─ mapper/          WordPressContentMapper
       ├─ controller/      WordPressConnectionController
       │                   WordPressContentController
       ├─ config/          WordPressProperties
       └─ exception/       CmsProviderException

database (PostgreSQL + Flyway)
  └─ V20__create_cms_tables.sql
       ├─ cms_connections  (org-scoped, encrypted credential)
       └─ cms_sync_logs    (append-only operation audit trail)
```

Each WordPress connection belongs to exactly one organization (`organization_id`
FK with `ON DELETE CASCADE`). Credentials are never stored in plaintext — the
Application Password is AES-256-GCM encrypted using the existing
`EncryptionService` before it touches the database.

---

## Security Design

| Threat | Mitigation |
|---|---|
| Credential exposure | AES-256-GCM encryption at rest; credential field never returned in any API response or log |
| SSRF | URL validated by `WordPressUrlValidator` (blocks private/loopback IPs, non-HTTP(S) schemes, credentials in URL); TCP socket pinned to the pre-validated IP to prevent DNS rebinding (TOCTOU) |
| Open-redirect SSRF | No redirect following in `WordPressRestClient` |
| Oversized response | Payload capped at `app.cms.wordpress.max-response-size-bytes` (default 5 MB) |
| Tenant data leakage | Every service call begins with `accessControl.requirePermission(actorId, orgId, ...)` which throws 404 for non-members (existence hiding) |
| Publish without authority | `CMS_PUBLISH` permission required; OWNER + ADMIN only |
| Content injection in preview | Preview strips `<script>` and `<style>` tags; no `dangerouslySetInnerHTML` |

---

## WordPress Prerequisites

1. **WordPress 5.6 or later** (Application Passwords shipped in 5.6).
2. The WordPress REST API must be publicly accessible
   (`/wp-json/wp/v2/` endpoint reachable from the YemomBizGrow backend).
3. Create an **Application Password** for the user account that will manage
   content:
   - Log in to WordPress Admin → Users → Profile → Application Passwords.
   - Enter a name (e.g., "YemomBizGrow") and click "Add New Application Password".
   - Copy the generated password (shown only once).
4. The WordPress user must have at least the **Editor** role to create, edit,
   and publish posts and pages via the REST API.
5. If your site uses HTTPS (required in production), ensure the SSL certificate
   is valid and trusted. Self-signed certificates are not accepted.

---

## Environment Variables

Add these to your `.env` or Render environment group:

```env
# ---- WordPress CMS Integration ----
# Production must use HTTPS; set to false only for local loopback testing.
WORDPRESS_REQUIRE_HTTPS=true

# Allow loopback URLs (127.0.0.1) in integration tests ONLY. Never true in prod.
WORDPRESS_ALLOW_LOOPBACK_FOR_TEST=false

# TCP connection timeout when reaching WordPress (seconds)
WORDPRESS_CONNECT_TIMEOUT_SECONDS=10

# Read timeout when reading a WordPress REST API response (seconds)
WORDPRESS_READ_TIMEOUT_SECONDS=20

# Maximum response payload accepted from WordPress (bytes, default 5 MB)
WORDPRESS_MAX_RESPONSE_SIZE_BYTES=5242880
```

These map to `app.cms.wordpress.*` in `application.yml`.

---

## API Reference

Base path: `/api/v1/organizations/{orgId}/cms/wordpress/connections`

### Connections

| Method | Path | Permission | Description |
|---|---|---|---|
| `GET` | `/` | `CMS_VIEW` | List all WordPress connections for the org |
| `POST` | `/` | `CMS_MANAGE` | Connect a new WordPress site (validates credentials) |
| `GET` | `/{connectionId}` | `CMS_VIEW` | Get connection details and status |
| `POST` | `/{connectionId}/validate` | `CMS_MANAGE` | Re-validate credentials |
| `POST` | `/{connectionId}/disconnect` | `CMS_MANAGE` | Disconnect (keep record, block content ops) |
| `DELETE` | `/{connectionId}` | `CMS_MANAGE` | Permanently delete connection and sync logs |

### Content — Posts

| Method | Path | Permission | Description |
|---|---|---|---|
| `GET` | `/{connectionId}/posts` | `CMS_VIEW` | List posts (paginated) |
| `POST` | `/{connectionId}/posts` | `CMS_MANAGE` | Create post (draft by default) |
| `GET` | `/{connectionId}/posts/{postId}` | `CMS_VIEW` | Get single post |
| `PUT` | `/{connectionId}/posts/{postId}` | `CMS_MANAGE` | Update post |
| `POST` | `/{connectionId}/posts/{postId}/publish` | `CMS_PUBLISH` | Publish post |
| `DELETE` | `/{connectionId}/posts/{postId}` | `CMS_MANAGE` | Delete post |

### Content — Pages

Same structure under `…/pages` and `…/pages/{pageId}`.

### Sync

| Method | Path | Permission | Description |
|---|---|---|---|
| `POST` | `/{connectionId}/sync` | `CMS_MANAGE` | Trigger manual sync (fetch counts, update status) |
| `GET` | `/{connectionId}/sync-logs` | `CMS_VIEW` | List sync and content operation audit logs |

---

## Permission Matrix

| Role | `CMS_VIEW` | `CMS_MANAGE` | `CMS_PUBLISH` |
|---|---|---|---|
| OWNER | ✅ | ✅ | ✅ |
| ADMIN | ✅ | ✅ | ✅ |
| MARKETING_MANAGER | ✅ | ✅ | ❌ |
| CONTENT_WRITER | ✅ | ❌ | ❌ |
| SEO_SPECIALIST | ✅ | ❌ | ❌ |
| ANALYST | ✅ | ❌ | ❌ |
| VIEWER | ✅ | ❌ | ❌ |

---

## Running E2E Tests

### Unit tests only (no Docker required)

```powershell
cd backend
.\mvnw.cmd test "-Dtest=WordPressUrlValidatorTest,WordPressRestClientTest,WordPressServiceTest,PermissionTest"
```

### Integration test (requires Docker for Testcontainers + loopback mock WP server)

```powershell
cd backend
.\mvnw.cmd verify "-Dit.test=WordPressCmsIT" "-DskipTests=true"
```

The integration test starts an in-process `HttpServer` on `127.0.0.1:0`
(random port) to simulate a real WordPress REST API. The backend is started
with:

```
app.cms.wordpress.require-https=false
app.cms.wordpress.allow-loopback-for-test=true
```

via `@TestPropertySource` — these settings are NEVER active in production.

### Playwright E2E (frontend, requires backend running)

The E2E spec always runs the **unauthenticated guard** test (expects redirect to
login). The full **lifecycle test** runs only when the env var is set:

```powershell
# Start backend with loopback WP allowed, then:
$env:E2E_WP_LOOPBACK = "true"
cd frontend
npx playwright test wordpress-cms
```

---

## Troubleshooting

| Symptom | Cause | Fix |
|---|---|---|
| `401 Unauthorized` on connect | Wrong username or Application Password | Regenerate the Application Password in WP Admin |
| `409 Conflict` on content ops | Connection is `DISCONNECTED` | Re-connect or delete and create a new connection |
| `400 Bad Request: HTTPS required` | Connecting to `http://` in production | Use `https://` for the site URL |
| `400 Bad Request: private address` | Site URL resolves to RFC-1918 IP | Site must be publicly reachable |
| `400 Bad Request: credentials in URL` | URL contains `user:pass@` | Remove credentials from URL; use the username/password fields |
| Sync shows `UNREACHABLE` status | WordPress site went offline or changed URL | Check the site and re-validate the connection |
| Preview shows raw HTML | WP returned rendered content with `rawEditable=false` | The WP user lacks edit permissions; use an Editor/Admin account |
