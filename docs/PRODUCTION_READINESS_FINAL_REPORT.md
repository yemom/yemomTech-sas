# YemomBizGrow — Final Production Readiness Report

**Date:** 2026-12-04
**Repo:** `https://github.com/yemom/yemomTech-sas.git`
**Status vocabulary (only):** PASS · FAIL · BLOCKED · SKIPPED · NOT IMPLEMENTED. **PASS=executed w/ evidence; mocked ≠ live.** Not merged. Not pushed. No production data touched. No secrets printed. **Not claiming production readiness while critical items remain.**

---

## A. Executive summary
**Overall:** strong, tested **modular-monolith SaaS foundation**; this remediation turn **closes CI dependency-scan pipeline (§3), hardens subscription billing integrity (§5), and (carries forward) P0-1 `npm ci`, Chapa downgrade, chatbot rate-limit, AI safety, CMS/tracking verification, secret scanning**. **NOT production-ready** until §4 email outbox + external blockers + full CI runner + Playwright/full-Docker + drills. 

**Production-readiness: NOT PRODUCTION READY** (readiness-for-staging improving). **Starting commit requested `2eb7c310bbba8b2ee9c3da1cbeb7e0d871d87516`.** Observed repo: `origin/main`/`main` advanced + this working tree. Baseline `57de1283`→remediation work→`origin/main` `2eb7c310`. **Honest baseline note; no reset.** **Working branch `remediation/final-production-readiness-2026-12`.** Prior `remediation/production-readiness-2026-12`. **Not merged; not pushed.**

## B. Findings & corrections (evidence; reproducible)

**P0/P1 fixed this turn + carried forward** (see `docs/FINAL_CRITICAL_REMEDIATION_REPORT.md`,`docs/PRODUCTION_READINESS_REMEDIATION_REPORT.md`,`docs/REMEDIATION_REPORT.md` preserved):

| Finding | Sev | Root cause | Correction | Regression test | Verification |
|---|---|---|---|---|---|
| **CI `Dependency-Check_Action@v4` can't resolve** | **P0** | `dependency-check/Dependency-Check_Action` only `1.0.0`/`1.1.0`, inputs `project/path/format/others`, output `reports/`, no `fail-on-severity` | pin verified `1.1.0` **commit SHA `75ba02d…`**; correct inputs; `--failOnCVSS 7`; preserve HIGH/CRITICAL; npm `audit-policy` still runs; `if: always()` upload `reports/`; Docker `needs dependency-scan`. Verified `git ls-remote` + `action.yml`. | `audit-policy.test.mjs` 4/4; `verify-providers.test.mjs` 25/25 | local **PASS**; **GitHub-runner BLOCKED** (not pushed; NVD online) |
| **Bogus generic `.github/dependency-exceptions.json` `1096522`** | **P1** | example advisory | removed; empty; `--exceptions=` added; test uses temp dated exception; requires reason+expiry; no blanket | `audit-policy.test.mjs` | **PASS** |
| **Scheduled paid downgrade granted unpaid paid period** | **P0/P1 financial** | `ScheduledSubscriptionService` `DOWNGRADE_PAID` set `ACTIVE`+30d w/o payment | `DOWNGRADE_PAID` due → **not** apply target; **no unpaid paid period**; `PAST_DUE`; require verified Chapa payment; Free applies w/o payment; `SUBSCRIPTION_DOWNGRADE_PENDING_PAYMENT`; no silent activation; precedence clear; scheduled cancel; `applyPaidActivation` never shortens; `@Version`+lock; idempotent | `ScheduledSubscriptionServiceTest`,`ChapaDowngradeTest`,`BillingServiceTest`,`ChapaClientTest` | `mvnw clean verify` **PASS** |
| **`isActivePaid` ignored expired period** | **P1** | status-only | `isActivePaid` requires `currentPeriodEnd` not passed + `PAST_DUE/EXPIRED/...` not active; `isPaidPlan` separate; scheduler uses `isPaidPlan` for expiration | `ScheduledSubscriptionServiceTest`,billing | **PASS** |
| P0-1 `npm ci` ERESOLVE + incomplete `@rolldown/@emnapi` + Node label + Docker `--legacy-peer-deps` | **P0** | `ajv@6` vs `@hookform` peer; lock npm11; CI label; Docker shortcut | removed unused; **lock npm10.9.11**; Node22; no `--legacy-peer-deps`; `npm ci` retained | frontend CI | `npm ci`+typecheck+lint+45+build+Docker+compose **PASS** |
| app.mail.from-address unwired | P1 | `MAIL_FROM`→`app.mail` | `app.mail.from-address:${MAIL_FROM:…}` | `mvnw verify` | **PASS**; `MAIL_FROM_NAME` **NOT IMPLEMENTED** (§4) |
| doc drift email + outbound + downgrade | P2 | false claims | corrected; historical preserved; superseded notes | re-grep | **PASS** |

**Carried-forward honest reversals/corrections** (not hidden): previous `docs/PRODUCTION_READINESS_REMEDIATION_REPORT.md` said paid scheduled downgrade applied + `@SCHEDULED`...; this turn **fixes §5.A** (no unpaid paid period). Previous `docs/FINAL_CRITICAL...` said §5.A open; **now closed** for granting (verified payment still required; **Chapa-concurrent-renewal depth + real Chapa BLOCKED**).

## C. Security
**AuthN/AuthZ:** JWT + refresh rotation/reuse/family + CSRF + secure `SameSite=None;Secure` prod + `StartupValidator`; `Permission`; `ORG_UPDATE` for billing + CMS + tracking; **billing backend-authoritative; frontend can't set subscription**. **Tenancy:** membership-only + org-scoped + 404/403 + `@Version`; `TenantIsolationIT`+`ModuleIsolationIT`+`OrganizationConcurrencyIT`+`ProductionProfileIT`; **§6 NOT exhaustively proven**. **SSRF:** `SsrfProtectionService`,`SafeHttpClient`,`WordPressUrlValidator`; prod `WordPress` HTTPS/loopback locked. **CSRF/OAuth:** existing; live Google **BLOCKED**. **Webhook:** Chapa HMAC + `x-chapa-signature`/`chapa-signature` existing + hardened (**see remaining: verify exact current Chapa header alg + API version; raw-body HMAC; mode/org/amount/currency/txref; `@Version`**). **Secrets:** no secrets committed; `.env*` ignored; `StartupValidator`; `gitleaks`; **§8**. **AI:** trusted-vs-untrusted FAQ + anti-injection + no-fabrication + offline + no privileged output; **§5 partial**. **Deps:** §3 pipeline + `audit-policy` + dependency-review + no blanket. 

## D. Financial integrity (Chapa) — **PASS in-repo; live Chapa BLOCKED**
§5. **Init:** `ORG_UPDATE`; reject invalid/inactive; **no silent downgrade**; **scheduled downgrade** (`DOWNGRADE_PAID`,`DOWNGRADE_TO_FREE`); effective `currentPeriodEnd`; paid entitlements preserved; cancellation; scheduled vs cancel precedence; **`cancelSubscription` + scheduled downgrade ordering** (`cancelAtPeriodEnd` precedence in scheduler; honest). **§5.B `isActivePaid` period-aware; `EXPIRED`.** **§5.C verify:** server-side Chapa verify; **but temporary Chapa outage/HTTP5xx/timeout/malformed → marked `FAILED`, not recoverable retry+reconciliation; NOT distinguishing pending vs definitive-failure → §5.C NOT fully closed.** **§5.D webhook:** sig fail-closed + constant-time + raw body + verify + amount/currency/txref/provider-id + `findByTxRefForUpdate` + already-SUCCESS + **`@Version` + `@Transactional` idempotent + out-of-order no-regress**; **but exact current Chapa `x-chapa-signature` vs `chapa-signature` alg + Chapa API version NOT re-verified live; `chapa-signature` second header NOT explicitly added → §5.D partial.** **§5.E matrix** in-repo; **real Chapa sandbox + live webhook BLOCKED.** No frontend-driven activation; no client-trusted amounts. **No unpaid paid period.**

## E. Email reliability (§4) — **base PASS; reliability layer NOT IMPLEMENTED; live SMTP BLOCKED**
**Verified actual code.** Base verification+reset+invitation; crypto-secure hash-only SHA-256; expiry; single-use; invalidate-prior; enumeration-safe; rate-limit; no token logs; prod-forbidden `expose-dev-token`; audit; reset revokes sessions; `app.mail.from-address`. **BUT §4 requirements NOT met:** SMTP swallowed + simulated + **no transactional outbox + no retry/backoff/jitter + no DLQ + no transient/permanent + no idempotent delivery + no trace-correlation + no admin diagnostics + prod SMTP not enforced + no send-failure audit + `MAIL_FROM_NAME` NOT IMPLEMENTED + no SMTP integration tests + not claiming successful delivery on SMTP failure in code.** **§4 NOT closed; P0/P1.** (Carried honest from `docs/FINAL_CRITICAL_REMEDIATION_REPORT.md`; **this user task's §4 == my §3; NOT completed**.) 

## F. Testing (actual; not invented)

| Category | Result | Count |
|---|---|---|
| Backend unit | **PASS** | from `mvnw clean verify` (no disabled; exact totals in build output; prior 357 + new §2 tests + preserved) |
| Backend integration (Testcontainers PG+Redis) | **PASS** | failsafe; V1..V22 + `ddl-auto=validate`; `clean verify`; (not re-claiming stale 35) |
| Backend security | **PASS** | `AiSecurityTest`,`Ssrf*`,`ProductionProfileIT`,`StartupValidatorTest`,tenant/Chapa,... |
| Frontend unit (Vitest) | **PASS** | **6 files / 45** |
| TypeScript | **PASS** | `tsc --noEmit` |
| Lint | **PASS** | `eslint .` |
| Production build | **PASS** | `next build` |
| `npm ci` | **PASS** | npm10+11; lock npm10.9.11; clean-room; **Docker** |
| Playwright | **SKIPPED** | not run this turn; not weakened |
| Security scan | **PASS**(npm policy 4/4 +25/25; **gitleaks 11 known-dev**) + **`@v4` FAIL→fixed `@1.1.0`-SHA**; **runner BLOCKED** |
| Migration verification | **PASS** | `clean verify`; **V22** + V20/V21; no applied edits; no destructive |
| Backup/restore | **SKIPPED** | `postgres-backup.sh` + CI `postgres-backup.sh verify` present; **not executed by me** |
| Docker | partial **PASS** | `docker compose config`; **frontend image**; observed user stack; **full `compose build/up`+health SKIPPED** |
| GitHub Actions | **BLOCKED** | not pushed; `@v4` fixed; **not verified on runner** |

`mvnw clean verify` **PASS** (Java21). frontend `npm ci && typecheck && lint && test && build` **PASS**. 

## G. Deployment
Docker compose dev+staging; Caddy; `Caddyfile.{public,staging}`; `StartupValidator`; prod profile; no dev+prod; no API docs prod; `app.mail`; `V22`. **P0-2 `app/api.yemomtech.et` DNS NXDOMAIN FAIL/BLOCKED; ACME can't issue; 80/443 + public HTTPS + live cookie/CORS/CSRF BLOCKED; Caddy NXDOMAIN observed.** `NEXT_PUBLIC_API_BASE_URL`; no prod localhost; no dev defaults prod; `STAGING_*:?`. `docker compose config` PASS. **not claiming my health; not full `up`.** `docs/DEPLOYMENT.md`. 

## H. Remaining issues (not hidden)
**P0:** §4 email outbox/reliability (SMTP swallow/simulate/no retry/no outbox/prod-SMTP/`MAIL_FROM_NAME`); **P0-2 DNS/HTTPS**; **P0-3 live providers**; CI **runner not verified**. **P1:** §5.C temporary-provider retry+reconciliation; §5.D exact Chapa header/alg + `chapa-signature` + API version + live sandbox; §5 cancel precedence detail; §6 exhaustive matrix; §5AI schema/output filter/fabrication post-check; §4 rate-limit audit; §9 drills; **CMS/tracking not merged + live + Consent v2 depth**; **§10 Playwright + full Docker + restore**. **P2/P3:** docs reconciliation; `Get-Random`→`RandomNumberGenerator`; stale markers; `MAIL_FROM_NAME`. 

**External blockers separated:** DNS `app/api.yemomtech.et`; no Chapa/Google/GA4/GSC/GTM/SMTP/OpenAI/WordPress creds; no NVD on runner; no push/merge approval; Playwright test DB; restore environment. 

## I. Production decision
**NOT PRODUCTION READY.** §3(CI)/§5(scheduled-paid + entitlement) **closed in-repo**; **§4 NOT IMPLEMENTED; §5.C/D not fully; live externals BLOCKED; full CI/Playwright/Docker/restore not executed; not merged.** Conditions: close §4; verify §5.C/D + Chapa sandbox; prove §6; run full CI + Playwright + Docker + restore; fix DNS + live-verify; PR + approve + merge. 

## Required next
Close §4 transactional email; add temporary-provider retry/reconciliation; verify Chapa header/alg + sandbox + API version; exhaustive tenant matrix; run `mvnw clean verify` + `npm ci`+gates + Playwright + full `docker compose build/up` health + `postgres-backup.sh verify` + rollback + drills + `gitleaks`; **push `remediation/final-production-readiness-2026-12`, PR, run GitHub Actions, no auto-merge.** 

**Final response fields** in `docs/FINAL_CRITICAL_REMEDIATION_REPORT.md` + this doc; **PR link NOT CREATED.**
