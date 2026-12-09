# YemomBizGrow — Production Remediation Plan

**Branch:** `remediation/yemombizgrow-production-readiness`  
**Date:** 2026-12-09  

---

## 1. Repository & Module Inventory

| Module | Location | Current Status | Key Findings |
|---|---|---|---|
| `auth` / `user` | `backend/.../auth`, `user` | Implemented & tested | JWT + refresh cookie + CSRF double-submit; `AuthController` updated to use `ClientIpResolver` (uncommitted). |
| `organization` / `membership` / `invitation` | `backend/.../organization`, `membership`, `invitation` | Implemented & tested | Role matrix (`Permission.java`), `AccessControlService` hides cross-tenant org existence (`404`). |
| `website` / `seo` | `backend/.../website`, `seo` | Implemented & tested | `SafeHttpClient` SSRF + IP pinning + HTTPS endpoint identification; `SeoAuditService` dispatches async crawl `afterCommit()`. |
| `cms` | `backend/.../cms` | Implemented (WordPress) | WordPress REST API integration + V20 schema; lacks provider-independent `CmsProviderAdapter` contract. |
| `tracking` | `backend/.../tracking` | Implemented (GTM + Conversions) | V21 schema, GTM config, Consent Mode v2, public/server conversion ingestion with DB deduplication. |
| `billing` | `backend/.../billing` | Implemented & hardened | Chapa checkout, constant-time HMAC-SHA256 webhook, V22/V23 `PaymentReconciliationService`, `ScheduledSubscriptionService`. |
| `crm` / `marketing` / `reporting` / `agency` | `backend/.../crm`, `marketing`, `reporting`, `agency` | Implemented & tested | Lead stages + `LeadQualifiedEvent`, campaigns, UTM attribution, agency-client links. |
| `ai` | `backend/.../ai` | Implemented & tested | `OfflineAiProvider` + `OpenAiProvider`, `AiGenerationGuard`, `PublicChatbotController` with rate limiting. |
| `common/email` | `backend/.../common/email` | **Defect (Critical)** | Synchronous `JavaMailSender` dispatch inside request thread; exceptions caught and logged, losing required emails. No outbox table or retry worker. |
| CI/CD | `.github/workflows/ci.yml` | **Defect (High)** | OWASP Maven plugin passes empty `"$NVD_ARG"` when `NVD_API_KEY` is unset, plugin version unpinned, no NVD cache; `frontend-test` runs `npm ci` without `--legacy-peer-deps`. |

---

## 2. Confirmed Defects & Remediation Scope

### D1. CI/CD & OWASP Dependency-Check Reliability (High)
- **File:** `.github/workflows/ci.yml`, `backend/pom.xml`
- **Root Cause:** Passing `"$NVD_ARG"` as a quoted empty string to `./mvnw` breaks Maven CLI parsing when `secrets.NVD_API_KEY` is unset; plugin version is unpinned; `frontend-test` uses `npm ci` while `frontend.Dockerfile` requires `--legacy-peer-deps`.
- **Fix:** Pin `org.owasp:dependency-check-maven` in `backend/pom.xml`, build Maven args cleanly without empty strings, add NVD data caching, and align `frontend-test` with `npm ci --legacy-peer-deps`.

### D2. Transactional Email Outbox (Critical)
- **Files:** `backend/src/main/java/com/YemomBizGrow/common/email/*`, new `notification/` module, `V24__create_email_outbox.sql`
- **Root Cause:** `DefaultEmailDelivery` sends synchronously and swallows `Exception`, causing silent email loss on transient SMTP errors or app restarts.
- **Fix:** Add Flyway `V24__create_email_outbox.sql`, `EmailOutbox` entity (`PENDING`, `PROCESSING`, `SENT`, `FAILED`, `DEAD_LETTER`), transactional enqueue inside business transactions, and a scheduled worker with `FOR UPDATE SKIP LOCKED`, exponential backoff with jitter, stale-lock recovery, and dead-letter handling. Add unit and SMTP integration tests.

### D3. Provider-Independent CMS Contract (Medium)
- **Files:** `backend/src/main/java/com/YemomBizGrow/cms/`
- **Root Cause:** CMS module couples directly to WordPress classes without an explicit provider contract.
- **Fix:** Introduce `CmsProviderClient` interface and provider registry returning honest `UNSUPPORTED` status for non-WordPress providers (Joomla, Shopify) while preserving WordPress behavior.

### D4. Local Verification Environment (Blocker Note)
- **Host JDK:** Default `java` on PATH is JDK 17 while project targets Java 21 (`C:\Program Files\Java\jdk-21`).
- **Docker Desktop:** Not running on host (`//./pipe/dockerDesktopLinuxEngine` unavailable), blocking Testcontainers (`*IT`) and Docker image builds during this local session.

---

## 3. Acceptance Criteria
1. Backend `./mvnw.cmd test` passes with JDK 21 (`0` failures).
2. Frontend `npm run typecheck`, `npm run lint`, `npm test`, and `npm run build` pass (`0` errors).
3. Email outbox unit + SMTP mock server tests verify persistence, retry backoff, dead-lettering, and recovery.
4. `.github/workflows/ci.yml` fixes OWASP Maven args, plugin pinning, NVD caching, and `npm ci --legacy-peer-deps`.
5. `docs/PRODUCTION_READINESS_REPORT.md` records exact executed commands, outputs, and honest status classifications.
