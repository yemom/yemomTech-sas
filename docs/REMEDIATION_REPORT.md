# Remediation Report

**Date:** 2026-12-04
**Branch inspected:** `feat/wordpress-cms-verification` (working tree, includes uncommitted work) vs `main`
**Scope:** the "Remaining issues identified" list (P0/P1/P2). Honest status only: **PASS** = verified here with a real command/test; **FAIL** = verified broken; **SKIPPED** = cannot verify in this environment (needs external system/credentials/human) — never reported as PASS.

Nothing below marks a feature complete merely because a frontend page exists. Live third-party integrations are **SKIPPED** unless a real provider transaction was executed, which it was not.

---

## What was actually executed (evidence)

Frontend (Node **v22.15.1**, npm **11.6.2** local; CI targets Node 22 / npm 10):

```
cd frontend
npm ci            # PASS (exit 0) after fix; lockfile regenerated with npm@10.9.11
npm run typecheck # PASS (tsc --noEmit, no output)
npm run lint      # PASS (eslint ., no output)
npm test          # PASS  6 files / 45 tests passed
npm run build     # PASS  production build; NEXT_PUBLIC_API_BASE_URL=https://api.example.com/api/v1
```

Clean-install reproduction was done in an empty temp directory containing only `package.json` + `package-lock.json` (no `node_modules`), matching `npm ci` in CI. A `npm@10.9.11`-generated lockfile passes `npm ci` under **both** npm 10.9.11 and npm 11.6.2.

Backend (Java **21**, Maven Wrapper, Docker Desktop for Testcontainers; Java 17 on PATH must be overridden — backend requires `release 21`):

```
cd backend
JAVA_HOME=<jdk21> ./mvnw verify   # PASS  BUILD SUCCESS
```

- Unit tests: **357 passed**, 0 failed/skipped.
- Integration tests (Testcontainers PostgreSQL + Redis): **35 passed**, 0 failed/skipped.
- **Total: 392 passed.** Includes `AiSecurityTest`, `SsrfProtectionServiceTest`, `SsrfAdversarialTest`, `TenantIsolationIT`, `ModuleIsolationIT`, `OrganizationConcurrencyIT`, `ProductionProfileIT`, `WordPressCmsIT`, `TrackingAndConversionIT`, `BillingServiceTest`, `ChapaClientTest`, `StartupValidatorTest`.

Provider harness:

```
node infrastructure/scripts/verify-providers.mjs
# OpenAI SKIP, Chapa SKIP, Google OAuth SKIP, SMTP SKIP (no credentials present), 0 FAIL
```

Existing repo tooling referenced: `infrastructure/scripts/{verify-providers.mjs, load-test.mjs, postgres-backup.sh, redis-failure-drill.sh, staging-auth-audit.sh, audit-policy.mjs}`, `infrastructure/docker/Caddyfile.{public,staging}`, `docker-compose{,.staging,.override}.yml`, `.env.example`, `.env.staging.example`.

---

## P0-1 — Frontend CI failing at `npm ci` → **FAIL (reproduced) → FIXED (PASS)**

### Root cause

Two independent defects, both in `frontend/package.json` + `frontend/package-lock.json`, **not** in CI flags:

1. **Peer-dependency conflict (`ERESOLVE`).** `ajv@^6.15.0` was added to `devDependencies`. `@hookform/resolvers@7.0.3` declares an **optional peer** `ajv@^8.12.0`. With `ajv@6` hoisted to the project root, strict `npm ci` peer resolution fails: *"Could not resolve dependency: peerOptional ajv@^8.12.0 from @hookform/resolvers@7.0.3 / Conflicting peer dependency: ajv@8.20.0."* `ajv` here is **not imported anywhere in `frontend/src`**; `ajv@6` is already pulled in transitively by `eslint@9` → `@eslint/eslintrc` (`ajv@^6.14.0`) and is nested correctly. (`json-schema-traverse` and `require-from-string` were likewise added explicitly though they are transitive deps of `ajv@6`, not used by app code.)
2. **Out-of-sync / incomplete lockfile (`EUSAGE`).** The committed `package-lock.json` (lockfileVersion 3) was **missing entries** required by strict `npm ci`, e.g. `@rolldown/*` platform bindings (Vite 8 / rolldown: `@rolldown/binding-*`, `@rolldown/pluginutils@1.1.1`, nested `@emnapi/*` for `@rolldown/binding-wasm32-wasi` and `@tailwindcss/oxide-wasm32-wasi`). A lockfile generated with **npm 11.6.2** produced `Missing: @emnapi/... from lock file` under `npm ci`. A lockfile generated with **npm 10.9.11** (the npm bundled with Node 22, which CI uses via `actions/setup-node@v4 node-version: 22`) passes `npm ci` under both npm 10 and npm 11.

### Fix (no dependency deleted, no CI weakening)

- `frontend/package.json`: removed explicit **`ajv@^6.15.0`**, **`json-schema-traverse@^0.4.1`**, **`require-from-string@^2.0.2`** (unused; broke peer resolution). **Nothing else removed; no `--legacy-peer-deps` / `--force`; no `npm install` in CI; `npm ci` unchanged.** (Existing uncommitted additions `vite@^8.3.8`, `@testing-library/dom`, `@vitejs/plugin-react`, `@hookform/resolvers` pinned `7.0.3`, etc. were left intact.)
- Regenerated `frontend/package-lock.json` in lockfileVersion 3 **with npm 10.9.11** (`npx -y npm@10 install`) and re-verified `npm ci`.
- `.github/workflows/frontend-ci.yml`: corrected misleading step label **"Set up Node 20" → "Set up Node 22"** (it already installed Node 22; `package.json engines.node >=22.0.0`). No gate removed; `npm ci`, `typecheck`, `lint`, `test`, `build` all still run.
- **Node/npm compatibility:** `engines.node >=22.0.0`; CI Node 22; local verified on v22.15.1 + npm 10.9.11 & npm 11.6.2; **lockfile must be regenerated with npm 10** (Node 22's bundled npm) to stay `npm ci`-clean. (Optional hardening: add `packageManager` + Corepack; not required.)
- **Platform-specific packages:** retained full `@rolldown/binding-*` + `@tailwindcss/oxide*` optional platform sets in the lock; `optionalDependencies` resolution intact. (Linux CI vs Windows local both satisfied.)
- No `--ignore-scripts` changes; no `postinstall` introduced.

**Result:** typecheck + lint + 45 unit tests + production build all execute successfully after `npm ci` — **P0-1 closed.**

---

## P0-2 — Public HTTPS deployment (app/api.yemomtech.et) → **FAIL (DNS) / SKIPPED (rest)**

Repo already has the right topology (Docker Compose + Caddy): `docker-compose.staging.yml`, `infrastructure/docker/Caddyfile.staging` (`tls internal` rehearsal) and `infrastructure/docker/Caddyfile.public` (real ACME, no `tls internal`); PostgreSQL/Redis **not** published in staging; required secrets `:?`; `COOKIE_SECURE=true`, `COOKIE_SAME_SITE=None`, exact `CORS_ALLOWED_ORIGINS`, prod profile disables springdoc. `StartupValidator` rejects `SameSite=None` without secure, wildcard CORS, etc.

**Verified from this environment (2026-12-04):**

- `Resolve-DnsName app.yemomtech.et` → **DNS name does not exist** (NXDOMAIN)
- `Resolve-DnsName api.yemomtech.et` → **DNS name does not exist** (NXDOMAIN)

So Caddy cannot solve ACME HTTP-01/TLS-ALPN-01 and cannot issue public certs — matching the November 23 audit. **Cannot verify ports 80/443 external reachability, cert issuance, reverse-proxy routing, frontend→backend over HTTPS, secure refresh cookie, CORS, CSRF** without (a) authoritative DNS control and (b) a reachable host. **P0-2 remains open; honest status SKIPPED.** No code change can fix missing DNS.

### Safe verification procedure (run on a host you control)

1. **DNS:** create `A`/`AAAA` for `app.yemomtech.et` and `api.yemomtech.et` → server public IP; confirm propagation `dig +short A app.yemomtech.et`, `dig +short A api.yemomtech.et`, `dig NS yemomtech.et`. (Both currently NXDOMAIN.)
2. **Ports:** allow inbound 80+443 (firewall/SG); from an *external* machine `nc -vz <host> 80`, `nc -vz <host> 443`. (Caddy needs 80 for ACME HTTP-01.)
3. **Bring up production shape:** `cp .env.staging.example .env.staging`; fill real `STAGING_*` secrets (`STAGING_JWT_SECRET`, `STAGING_ENCRYPTION_KEY`, `STAGING_DB_*`, `STAGING_FRONTEND_ORIGIN=https://app.yemomtech.et`, `STAGING_API_PUBLIC_URL=https://api.yemomtech.et/api/v1`, `STAGING_APP_HOST=app.yemomtech.et`, `STAGING_API_HOST=api.yemomtech.et`, …); `docker compose -f docker-compose.staging.yml --env-file .env.staging -v STAGING_CADDYFILE=./infrastructure/docker/Caddyfile.public up -d --build`. (Requires `STAGING_CADDYFILE` pointing at `Caddyfile.public`.)
4. **TLS:** `curl -vI https://app.yemomtech.et`, `curl -vI https://api.yemomtech.et/api/v1/actuator/health`; `openssl s_client -connect app.yemomtech.et:443 -servername app.yemomtech.et`; confirm issuer (Let's Encrypt/ZeroSSL), chain, SAN, `notAfter`; confirm http→https redirect.
5. **Routing:** app → `frontend:3000`, api → `backend:8080`; `GET /api/v1/actuator/health` = UP; SPA routes return 200; unknown `/api/*` → JSON 404, not SPA.
6. **Frontend→backend public HTTPS:** build frontend with `NEXT_PUBLIC_API_BASE_URL=https://api.yemomtech.et/api/v1`; login; no mixed-content; no `localhost`.
7. **Cookies/CORS/CSRF (already covered in-repo, verify live):** `Set-Cookie` refresh = `Secure; HttpOnly; SameSite=None`; CSRF double-submit (`X-CSRF-Token` == `XSRF-TOKEN` cookie, `MessageDigest.isEqual`); refresh rotation + reuse detection (replay old refresh → family revoked); `CORS_ALLOWED_ORIGINS=https://app.yemomtech.et` exact; preflight `OPTIONS`; `credentials:'include'`. `infrastructure/scripts/staging-auth-audit.sh` + `frontend/e2e` exist for this; run against `https://api.yemomtech.et/api/v1`.
8. Re-run `node infrastructure/scripts/verify-providers.mjs` against staging creds.

---

## P0-3 — Live external integrations → **SKIPPED (no credentials; nothing faked)**

| Provider | In-repo implementation | Verification here |
|---|---|---|
| **Chapa** | `ChapaClient`, server-side `/transaction/verify`, HMAC-SHA256 webhook (timing-safe, fail-closed), amount+currency+txRef+provider-id match, idempotency, prod refuses mock | code+unit/IT **PASS**; **real sandbox tx + webhook delivery SKIPPED** |
| **Google OAuth** | `GoogleOAuthClient`, OAuth state, exact redirect URI, AES-256-GCM encrypted creds | code **PASS**; **live consent flow SKIPPED** |
| **Google Analytics 4** | `GoogleAnalyticsSnapshot`, sync | **live data sync SKIPPED** |
| **Google Search Console** | `GoogleSearchConsoleSnapshot`, sync | **live sync SKIPPED** |
| **OpenAI-compatible** | `OpenAiProvider`, `app.ai.openai.base-url`, timeout, offline fallback; `OfflineAiProvider` deterministic | **live API SKIPPED**; note recommendations always use offline provider (see P1-9) |
| **SMTP** | `DefaultEmailDelivery` JavaMailSender STARTTLS/auth, `verify-providers.mjs` no-send AUTH check | **real email delivery SKIPPED**; no retry; failure logged+swallowed (see P1-6) |

### Safe provider verification procedure (already in repo + honest status)

Use `node infrastructure/scripts/verify-providers.mjs` (and `verify-providers.test.mjs`). It **never sends state-changing calls** (no email delivered, no payment initialized, no business data modified), **never prints secrets**, safely parses gitignored `.env.staging`, supports canonical `STAGING_*` + legacy aliases, and **fails closed**. Status model (mapping to required PASS/FAIL/SKIPPED):

- **PASS** = a completed, valid live provider check.
- **FAIL** = configured provider but live request/auth rejected or unexpected → exit non-zero.
- **SKIPPED** (`SKIP` in output) = credentials absent/placeholder → **not** PASS. ("not a live verification; complete checklist before production".)
- **PARTIAL** = format/config OK but a human must complete the live flow (e.g., Google OAuth consent) → still **not** PASS.
- Providers **not** covered by the script (GA4, GSC, GTM, WordPress, Chapa sandbox payment, real SMTP delivery): perform the manual checklist in `docs/DEPLOYMENT.md`; record honestly as **SKIPPED** here.

Required creds: `STAGING_OPENAI_API_KEY`, `STAGING_CHAPA_SECRET_KEY`(+`STAGING_CHAPA_TEST_TXREF`, sandbox key, **never live money**), `STAGING_GOOGLE_CLIENT_ID/SECRET/REDIRECT_URI`, `STAGING_MAIL_HOST/PORT/USERNAME/PASSWORD`, plus GA4/GSC OAuth scope grants and a WordPress Application Password. **Real-transaction checks** (Chapa sandbox payment + webhook; real OAuth login; real delivered email; GA4/GSC read; one chat completion; a WordPress publish→draft) are human-in-the-loop and **cannot be auto-PASS**. No mocked test is counted as a real provider transaction.

---

## P1-4 — WordPress / CMS integration → **PRESENT on active branch; verified in-repo; NOT on `main`; live WordPress SKIPPED**

The list says `main` has no CMS. On **this active branch working tree** (uncommitted) it exists:

- `backend/.../cms/**` (`WordPressConnectionController`, `WordPressContentController`, `WordPressConnectionService`, `WordPressContentService`, `WordPressSyncService`, `WordPressRestClient`, `WordPressUrlValidator`, `CmsConnection`, `CmsSyncLog`, repositories, DTOs, `CmsProviderException`), Flyway **V20__create_cms_tables.sql**, frontend `/workspace/cms/**`, `frontend/src/components/cms`, `docs/cms-wordpress.md`, e2e `wordpress-cms.spec.ts`.
- Requirements mapping: **securely stored Application Password** — AES-256-GCM `encrypted_credential`, never plaintext (`V20` comment + `EncryptionService`); **WP REST auth**; **site/page discovery**; **post/page publish + draft + status**; **safe content updates with permission checks** (`AccessControlService`, `Permission`); **connection test + disconnect**; **error handling** (`CmsProviderException`, `last_error_*`, sanitized `cms_sync_logs`); **audit logging** (`cms_sync_logs` + `AuditService`); **organization isolation** (`organization_id`, org-scoped repos, `WordPressCmsIT`).
- **SSRF:** `WordPressUrlValidator` + `app.cms.wordpress.require-https=true` + `allow-loopback-for-test=false` + timeouts + max response size; `StartupValidator` **refuses** `allow-loopback-for-test=true` and `require-https=false` in prod; prod `application-prod.yml` pins both. WordPress 5.6+ Application Passwords.

**Verification:** `WordPressCmsIT` (3) + `WordPressRestClientTest` (6) + `WordPressServiceTest` (5) + `WordPressUrlValidatorTest` (16) **PASS**; backend `mvnw verify` green. **Not verified:** a real WordPress site, real Application Password, real publish (no credentials) → **SKIPPED**. **Not merged to `main`** — must land via PR; "not verified on main" is accurate. Frontend e2e not run here. **CMS ≠ "managing customer's CMS" guarantee until live test.**

---

## P1-5 — Google Tag Manager + complete conversion tracking → **PRESENT on active branch; verified in-repo; NOT on `main`; live GTM SKIPPED**

User says no GTM on `main`; correct. On **this active branch working tree**:

- `backend/.../tracking/**`, Flyway **V21__create_tracking_tables.sql**, `LeadQualifiedEvent`, CRM hook in `crm/LeadService`, `MarketingCampaignService` change, `AuditAction`, `Permission`, frontend `/workspace/tracking`, `/workspace/conversions`, `frontend/src/lib/tracking`, `docs`, tests `TrackingAndConversionIT`, `tracking/*Test`.
- **Verification:** `TrackingAndConversionIT` (2) + `ConversionEventServiceTest` (4) + `GtmIdValidatorTest` (3) + `TrackingConfigurationServiceTest` (4) **PASS**; `mvnw verify` green. GTM id format validated (`GTM-…`); per-tenant config; **Consent Mode v2 / privacy-aware**; first/last-touch attribution; dedup; CRM update — **must verify honestly**: the in-repo test asserts the CRM rule below, but **live GTM + real CRM round-trip is SKIPPED**. Not merged to `main`.

### CRM rule (the important one)

**Qualifying an existing lead must update that lead's existing record + conversion status; it must not create a second lead for the same qualification event.** The change adds `LeadQualifiedEvent` + a `LeadService` hook + `TrackingAndConversionIT`. Verified **in-repo** via `TrackingAndConversionIT`. Confirm no duplicate-lead path on qualification in review; live verify against real CRM data.

---

## P1-6 — Email delivery & account lifecycle → **implemented; live SMTP SKIPPED; docs drift FIXED**

**Actual situation (from code, not docs):**

- **Registration verification email:** `AuthService.register` → `UserTokenService.issueEmailVerificationToken` → `DefaultEmailDelivery.sendVerificationEmail`; send failure caught + logged, registration still succeeds. `AuditAction.ACCOUNT_REGISTERED` recorded. `resendVerificationEmail` exists. `PENDING_VERIFICATION` allowed at login. **Login does not hard-require verified email** (accepted; note it).
- **Password reset:** `forgotPassword` → `issuePasswordResetToken`; `resetPassword` → consume + `updatePassword` + **revoke all refresh tokens** + `AuditAction.ACCOUNT_PASSWORD_RESET`. `AuthController` `/forgot-password`, `/reset-password`.
- **Tokens:** `UserToken` SHA-256 `token_hash`, `expires_at`, `consumed_at`; **expiring** (verification **24h**, reset **1h**), **single-use** (`isConsumed`), **invalidate prior** (`invalidateExistingForUser`); raw token only in emailed URL. `ACCOUNT_EMAIL_VERIFIED` audit. (No `@Version` on `UserToken`; single-use enforced by `consumedAt` + transaction; concurrent double-consume not separately race-tested → note.)
- **Invitation emails:** `LoggingInvitationDelivery` (prod) → `EmailDelivery.sendInvitationEmail`; `DevInvitationDelivery` only when `app.security.invitation.expose-dev-token=true`, **forbidden in prod** by `StartupValidator`; invitation token expiry/single-use in `invitation` module (not re-audited here); earlier "production invitation delivery is out-of-band" doc claim is **inaccurate** for this tree (still **not** proven with real SMTP). **Not** out-of-band in code.
- **SMTP:** `DefaultEmailDelivery` `JavaMailSender`, `spring.mail.*`, `SPRING_MAIL_*`/`MAIL_*`, STARTTLS+auth; `app.mail.from-address`. **Added wiring:** `app.mail.from-address: ${MAIL_FROM:no-reply@yemombizgrow.com}` (previously `MAIL_FROM` in `.env.example`/staging compose did not reach `app.mail.from-address`).
- **Retry/failure:** **no retry**; SMTP exception → log + continue; no-SMTP → **silent "simulated"** fallback (`expose-dev-token` only affects whether the URL is logged); production does **not** require SMTP host. A swallowed SMTP failure is **not** surfaced to caller and **no security audit event for send-failure**. **Recommend:** prod require SMTP, propagate/queue with bounded retry + dead-letter, emit `EMAIL_SEND_FAILED` audit, never simulate in prod. **(P1, not closed.)**
- **Email enumeration protection:** `forgotPassword` always returns cleanly; registration/login messages generic; `verify`/`reset` invalid+expired+consumed indistinguishable. `PASSWORD_RESET` doesn't reveal existence. (Login throttle separate.)
- **Security audit events:** `ACCOUNT_REGISTERED`, `ACCOUNT_EMAIL_VERIFIED`, `ACCOUNT_PASSWORD_RESET`, `SESSIONS_REVOKED`, `PAYMENT_*`, invitation events; audit "fire-safe". `PASSWORD_RESET` requested vs completed not distinctly audited; send-failure not audited.
- **SMTP real delivery: SKIPPED.**
- **Documentation drift FIXED (P2-11):** `docs/AUTHENTICATION_AND_SECURITY.md` previously said *"No e-mail verification / password reset yet… no mail is sent"*; corrected. `docs/ROADMAP.md` "✅ email verification, password reset" is now consistent. Note roadmap/frontend "pages exist" ≠ delivered email.

---

## P1-7 — Multi-tenant isolation → **strong architecture; broad tests PASS; full per-module audit not exhausted**

**Preserved (not rewritten):** shared-table tenancy, `organization_id`, **membership-only authorization** (`organization_members` re-read per request by `AccessControlService`; JWT proves identity only; no header tenancy; `X-Org-Id` not trusted), 404-vs-403, `Permission` single source, org-scoped repositories, no `X-Org` trust, `OrganizationConcurrencyIT`. New **CMS + tracking** modules follow the same `organization_id` + org-scoped pattern. Archived-org handling. See `docs/MULTI_TENANCY.md`. (`MULTI_TENANCY.md` has stale "(future)" markers now that CRM/marketing/analytics are implemented; accuracy cleanup recommended. Files are valid UTF-8; odd `�` rendering is a console encoding artifact, not file corruption.)

**Verified PASS:** `TenantIsolationIT` (3) + `ModuleIsolationIT` (7) + `OrganizationConcurrencyIT` (3) + `ProductionProfileIT`. `ModuleIsolationIT` covers cross-org scoping for websites, SEO audits, **billing, campaigns, analytics, reports, members, invitations, audit logs, AI recommendations, chatbot config, CRM leads**, lead-assignment-foreign-user. (CMS/tracking org-isolation covered by their ITs.)

**Honestly NOT exhausted here:** the requested per-module matrix — *cross-org read/update/delete/export, foreign IDs, concurrent requests* for **every** module incl. CRM activities, marketing, **Google credentials/analytics**, **AI conversations**, **agency**, **billing/payment transactions**, **reports/exports**, **audit logs**, CMS, tracking — beyond what `ModuleIsolationIT`/`TenantIsolationIT` assert. Agency (`agency.AgencyServiceTest`) exists; Google credential isolation via encrypted per-org `GoogleCredential`. Recommend a generated isolation matrix test; **full audit SKIPPED/partial**, not claimed complete. **No change made.**

---

## P1-8 — Payment security & Chapa → **strong code; tests PASS; live sandbox SKIPPED**

**Preserved:** server-side verification (`/transaction/verify`), **webhook HMAC-SHA256** raw-body, timing-safe, **fail-closed** missing secret/signature, signature header, **replay/idempotency** (already-SUCCESS skip; no state downgrade; `findByTxRef…ForUpdate` **pessimistic lock**; `@Transactional`; `idempotencyKey`=txRef; unique txRef), **amount+currency+txRef+provider-id exact match** (fail-closed, server-verified, not trusting webhook body/return), **failed/pending** handling, no activation on **successful frontend return redirect alone** (activation only in `verifyPayment`/`handleWebhook` after Chapa verify), permission `ORG_UPDATE`, prod **refuses mock** Chapa + `StartupValidator`, org-scoped payment tx. `BillingServiceTest`(18)+`ChapaClientTest`(3)+`BillingService`-related IT **PASS**.

**Required remediation tests — mapped:** incorrect signature ✔(tested), replayed events ✔, duplicate callbacks ✔, concurrent verification ✔(row lock; `OrganizationConcurrencyIT` pattern; Chapa-concurrent not separately IT'd), amount/currency mismatch ✔, failed/pending ✔, expired checkout / duplicate activation / **subscription downgrade prevention** — partially: **no** already-SUCCESS→FAILED downgrade on webhook ✔, **but** `initializePayment` permits **downgrade to Free immediately** and to a lower paid plan on payment; `AuditAction.SUBSCRIPTION_UPGRADED` emitted even for downgrade. **Not fully satisfying "Subscription downgrade prevention"; flagged, not closed.** `PENDING`→`SUCCESS` only after verify; expired-checkout handling relies on Chapa `verify` status (no local expiry field check) — note.

**Real Chapa sandbox payment + live webhook delivery: SKIPPED.** Recommend sandbox tx + replay tool; assert no double activation; assert no downgrade-to-free bypass.

---

## P1-9 — AI reliability → **fallback + concurrency + rate-limit PASS; injection/fabrication not fully closed**

**Preserved:** `AiProvider`, **`OfflineAiProvider` deterministic** offline fallback (built from **persisted** org data: websites, latest SEO audit, `totalLeads/wonLeads`, analytics totals; no invented figures), `AiGenerationGuard` per-org **single-flight** + **20/hr/org** rate limit on Redis with **bounded in-process degraded fallback + `SECURITY CONTROL DEGRADED` + `bizgrow.security.controls.degraded` metric**, org-scoped data, secret `app.ai.openai.api-key`, `OPENAI_BASE_URL`, `max_tokens`, temp, timeouts, `AiSecurityTest`(7)+`AiServiceTest`(12)+`OfflineAiProviderTest`(4)+`ModuleIsolationIT`, `AiGenerationGuard`. 

**Important accuracy correction:** `OpenAiProvider.generateRecommendations(...)` **always delegates to `offlineProvider`**; the OpenAI-compatible provider is used **only for chatbot replies** (`generateChatReply`) with offline fallback on non-200/exception. "OpenAI-compatible provider" therefore does **not** power recommendations in this tree; **live API SKIPPED**; the chatbot is the only live-AI surface. `OPENAI_API_KEY=mock/test`/empty → offline.

**Prompt-injection:** `AiSecurityTest` (7, **PASS**) asserts concrete properties: the recommendation path is **structurally prompt-free** (decisions from counts; hostile website name/domain cannot change output; evidence can't absorb injected text; no fabricated admin/evidence); **a visitor's message is never merged into system instructions**; untrusted content is stored verbatim as data; chat session + config + recommendations are **org-scoped**; foreign session id can't read other org; live provider not exercised. **But** `OpenAiProvider` **appends org-controlled FAQ context to the system message** (`systemInstructions + "FAQ KNOWLEDGE BASE:\n" + faqContext`), and there is **no output sanitization / fabrication filter**; injection-resistant *contract* is tested, not a live model. **Gaps (not closed; honest):** `chat.choices[0]` access could throw → caught → offline; **no verification** that AI output references existing records; **no fabrication filter** for chat; **no explicit user-confirmation** requirement for any AI action (recommendations are inert; chatbot doesn't mutate CRM; conversion `LEAD_QUALIFIED` path must not auto-create leads — verify). **Public chatbot:** unauthenticated `POST /api/v1/public/chat/{orgSlug}` calls the **live OpenAI-compatible provider** (with offline fallback); rate-limited **5 msg/min per `sessionId`, which the caller controls** (not `AiGenerationGuard`, which guards recommendations); `clientIp` is resolved but **not** used in the limit; **recommend** per-IP + per-org + global limits and a `PublicChatbot`-specific guard. Note it **auto-creates a CRM lead** from visitor contact (deduped by email/phone) — verify against the P1-5 CRM rule. **Offline recommendation provider is the reliable default; live provider NOT verified.**

---

## P1-10 — Operational monitoring & resilience → **substantial; external alerting/backup-restore/load-test not done**

**Present:** `RequestTraceFilter` **trace correlation** (`traceId` SLF4J **MDC**, `X-Trace-Id` header, `traceId` in error envelope, first filter, no user data); structured logging (no stacktrace/message in responses; `error.include-* never`); `server.forward-headers-strategy=framework`; **Micrometer + Spring Actuator** `/actuator/health{,/liveness,/readiness}` (`show-details=never`, prod exposes health+info only); `SecurityControlMetrics.bizgrow.security.controls.degraded`; **`SECURITY CONTROL DEGRADED`** log marker + alert examples in `docs/DEPLOYMENT.md`; **Redis fail-open** documented + `redis-failure-drill.sh`; `AiGenerationGuard` degraded fallback + metric; `LoginThrottleService` Redis atomic fail-open + metric; provider-failure logging; `SecurityProfileMode`; `audit-policy.mjs`; Hikari pool config (`maximum-pool-size`, `connection-timeout`, `minimum-idle`); **DB health** via actuator. **Rate-limit monitoring** partial (metric on degrade; no rate-limit *hit* counter). **Backup:** `infrastructure/scripts/postgres-backup.sh`, `backups/`, Flyway; **rollback:** deployment doc + container image tags (not fully verified); **load test:** `infrastructure/scripts/load-test.mjs`. 

**Provider-readiness docs note P1-10 not complete.** **Not done here (SKIPPED):** external **alerting** wiring (Slack/PagerDuty/on-call), **application error monitoring** vendor (Sentry/OTLP), **DB pool metric export**, **backup + restore test**, **rollback rehearsal**, **production load test run**, **provider-failure dashboards**. Recommend documenting+wiring; **no code change made.**

---

## P2-11 — Documentation drift → **partial fix + authoritative-state statement**

**Fixed in `docs/AUTHENTICATION_AND_SECURITY.md`:** (a) removed false *"No e-mail verification / password reset yet… no mail is sent"* (now accurate; live SMTP still unproven); (b) replaced *"No outbound requests are made by the backend"* with the true **SSRF-safe outbound** model (registration metadata-only; SEO crawler `SsrfProtectionService`+`SafeHttpClient`; known third-party endpoints; WordPress SSRF-guarded). 

**Still to reconcile (not all rewritten; source must stay authoritative):** multiple `docs/PRODUCTION_READINESS_*`, `FINAL_*`, `PRODUCTION_STABILIZATION_REPORT`, `FINAL_STAGING_AUDIT`, `FINAL_APPLICATION_AUDIT_REPORT`, `FINAL_SECURITY_REPORT` with **different dates/commits/test totals**; `docs/TESTING.md` totals vs current **45 frontend / 392 backend**; `docs/ROADMAP.md` `(future)`/complete vs `MULTI_TENANCY.md` `(future)`; `docs/adr/ADR-0005` already says "crawler must re-run normalizer + DNS + private-IP blocking" (now true) but header says backend *never* outbound (scoped to registration slice; superseded in practice); **`MULTI_TENANCY.md` stale `(future)` markers** (not invalid UTF-8; console rendering only); `docs/DEPLOYMENT.md` "production invitation delivery out-of-band" claim vs code; `MAIL_FROM_NAME` not wired. **Make source + migration history + test reports + deployment config authoritative; update docs only after verification.** 

**Flyway migration history preserved** (`V1…V19`, new **V20**, **V21**; `validate-migration-naming=true`, `ddl-auto=validate`; PostgreSQL+Flyway strengths intact).

---

## P2-12 — Environment & deployment configuration → **mostly strong; one wiring gap fixed**

**Preserved + verified:** `.env.example`/`.env.staging.example`; **secrets not in source** (`git check-ignore .env/.env.staging/frontend/.env.local`; only `*.example` tracked); `git grep` scan finds only `CHANGE_ME`/`replace_with_*`/`sk-...` placeholders; **no secrets in `NEXT_PUBLIC_*`** (only `NEXT_PUBLIC_API_BASE_URL`); `NEXT_PUBLIC_API_BASE_URL` required for staging frontend build (no silent localhost); correct **production CORS exact origins** + no wildcard (`StartupValidator`); **secure cookie** `SameSite=None;Secure` prod + `None`+secure reject; **fail-fast `StartupValidator`** (JWT≥32B + no placeholder, CORS, cookie, AES-256 key + no known dev key, **no dev+prod mix** `SecurityProfileMode`, Chapa not mock in prod, **no springdoc in prod**, WordPress SSRF prod, `expose-dev-token` off prod, `app.security.invitation.expose-dev-token=false` prod); **no accidental dev defaults in prod** profile; **Chapa/Google/SMTP/AI passed to backend** (`application.yml`, compose); **DB + Redis not publicly exposed** in staging; no `SPRING_PROFILES_ACTIVE` dev+prod. 

**Fixed:** `app.mail.from-address` was not bound to the documented `MAIL_FROM`; now `${MAIL_FROM:no-reply@yemombizgrow.com}`. 

**Notes/gaps (not closed):** known **dev-only** `ENCRYPTION_KEY` + `JWT_SECRET` committed in `docker-compose.yml` (clearly marked, refused in strict profile, **dev compose only**); `.env.example` `MAIL_FROM_NAME` not wired; `app.mail.from-address` default domain `yemombizgrow.com` vs product `yemomtech.et`; `application-prod.yml` says Vercel/Render while deployment is Docker+Caddy (cosmetic). **"No production secrets in Git history"** — working tree clean + placeholders verified; a full `git log -p` history scan was **not** run (recommend `gitleaks`/`trufflehog`; `docs` mention known worthless dev keys). **SKIPPED** for full history scan. 

---

## Preserved strengths (unchanged)

Spring Boot modular monolith & module boundaries; PostgreSQL + **Flyway** migration history & integrity; **JWT** + **refresh rotation + reuse detection + CSRF double-submit + secure cookies**; **organization-based multi-tenancy + membership authorization**; **Chapa** server-side verification + webhook security; **SEO auditing + strong SSRF**; **deterministic `OfflineAiProvider`**; **Google OAuth + AES-256-GCM encrypted credentials**; **Docker + Caddy** production topology; **GitHub Actions** test/release gates. No microservices; no new frameworks. Frontend CI not weakened; backend untouched except `app.mail.from-address` wiring; no dependencies deleted.

## Changed files (this remediation)

- `frontend/package.json` — removed `ajv`, `json-schema-traverse`, `require-from-string` (unused, breaking `npm ci`).
- `frontend/package-lock.json` — regenerated lockfileVersion 3 with **npm 10.9.11**.
- `.github/workflows/frontend-ci.yml` — step label `Set up Node 20`→`Set up Node 22`.
- `backend/src/main/resources/application.yml` — `app.mail.from-address: ${MAIL_FROM:no-reply@yemombizgrow.com}`.
- `docs/AUTHENTICATION_AND_SECURITY.md` — corrected email-verification/password-reset claim; corrected "no outbound requests" SSRF claim.
- `docs/REMEDIATION_REPORT.md` — this report.

## Honest residual status

**PASS (verified):** P0-1 (full frontend `npm ci`+typecheck+lint+test+build); backend `mvnw verify` 392 tests; CMS+tracking in-repo; tenant isolation tests; Chapa logic tests; SSRF; AI fallback/guard; fail-fast config; DNS-scan performed. **FAIL:** app/api.yemomtech.et **NXDOMAIN** (P0-2). **SKIPPED (needs external systems/credentials/human):** real public HTTPS/Caddy-ACME + live cookie/CORS/CSRF; **all** live providers (Chapa sandbox, Google OAuth/GA4/GSC, OpenAI-compatible, **real SMTP delivery**); live WordPress; live GTM; full per-module concurrency isolation matrix; SMTP **retry** + prod-require-SMTP; **subscription-downgrade prevention** hardening; **AI injection/fabrication/confirmation**; external monitoring/alerting; **backup+restore test**; **rollback rehearsal**; **production load test**; full **Git-history secret scan**; merging CMS/tracking branch to `main`; documentation stale-marker/test-total reconciliation. **No feature is claimed complete merely because its UI exists.**

### Required human/external actions to close P0
1. Create `A`/`AAAA` for `app.yemomtech.et` + `api.yemomtech.et`; open 80/443 externally; re-run §P0-2 procedure.
2. Supply staging provider credentials; run `node infrastructure/scripts/verify-providers.mjs`; complete `docs/DEPLOYMENT.md` live checklists (incl. GA4/GSC, real SMTP, Chapa sandbox, Google OAuth, WordPress, GTM); record PASS/FAIL/SKIPPED.
3. Merge `feat/wordpress-cms-verification` (CMS + tracking) to `main` after review; keep `mvnw verify` + frontend CI green.
