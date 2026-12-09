# Phase 1 — Acceptance Test Strategy

**No tests added in Phase 1.** Reuse `JUnit5`,`Mockito`,`AssertJ`,`SpringBootTest`,`Testcontainers`,`PostgreSQL`,`Redis`,`Vitest`,`TestingLibrary`,`Playwright`, `MockMvc`,`Mockito`. No new framework. Live provider `NOT VERIFIED`. 

## Backend unit

`AgentOrchestrator`,`AgentContext`,`AgentToolRegistry`,`schema`,`permission`,`output`,`approval`,`idempotency`,`notification`,`scheduler`,`retry`,`ROAS`,`SEO`,`Google`,`Telegram`,`Gemini` malformed, `OpenAi` preserve, offline. No DB. 

## Backend integration (`*IT`, Testcontainers)

Real Spring + Postgres + Redis + Flyway. Tool `get...`, `create...`, approval, scheduled. `TenantIsolationIT`,`ModuleIsolationIT`,`OrganizationConcurrencyIT`,`VerticalSliceIT`,`ProductionProfileIT`,`AiSecurityTest`. 

## Controller tests

`@Valid`,`CurrentUser`,`organization`,`permission`,`Pagination`,`PageResponse`,`ErrorResponse`,`traceId`,`CSRF`,`HTTP`. 

## Security tests (critical scenarios 1-10 + more)

1 `Organization A manager cannot retrieve Organization B's marketing metrics through an AI tool`. 
2 cannot retrieve org B SEO/campaign/CRM/Google/agent/conversation/approval/notification/report/file/export. 
3 `AI cannot execute unauthorized tool`. unknown tool. 
4 `AI cannot approve its own proposed action`. 
5 `Expired approvals cannot be executed`. 
6 `Modified action payloads cannot reuse previous approvals`. 
7 `Duplicate requests do not create duplicate business actions`. 
8 `Failed external notifications are not marked successful`. 
9 `Prompt injection in website content cannot override system policies`. 
10 `AI cannot directly access database credentials`. 
11 `Unauthorized users cannot view agent conversation history`. 
12 reauth scheduled. 13 agency. 14 no `organizationId` from model. 15 no SQL/shell. 16 no secret. 17 no provider output injection. 18 no ad auto. 19 `PURCHASE` server. 20 no self. 

## Gemini response validation tests

malformed, empty, oversized, unknown tool, invalid schema, extra fields, invalid enum, `organizationId`, no `EXECUTED_ACTION` trust, provider failure, no API key, no secret logs, no infinite. `getChoices[0]`. 

## Tool tests

for each `03`: schema, permission, org, service mapping, output, error, no mutation read, no approval read, sensitive approval, idempotency, no external. 

## Approval tests

proposal, no payload after, expired, reused, rejected, `actor`, org, no AI, `hash`, `expiresAt`, `consumedAt`, reauth, no auto. 

## Idempotency tests

`idempotencyKey`,`requestId`,`eventId`,`proposal`,`job`,`notification`,`tracking`, concurrency `@Version`,`@Lock`, unique. 

## Scheduler tests

persistent, atomic claim, two workers, `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING`, lease, stale, crash, restart, bounded, backoff jitter, permanent, reauth, no lost, no `@Scheduled` only. 

## Retry tests

transient vs permanent, max, no duplicate, `429 retry_after`, provider unknown, no false success. 

## Flyway migration tests

`mvnw verify`, clean + upgrade, `ddl-auto=validate`, no edit applied, constraints, `V24` future, Testcontainers, backup restore. 

## Telegram adapter tests

`getMe`,`sendMessage`, `ok`,`result`,`429`,`retry_after`, `1/sec`,`20/min`,`30`, no token, no send without approval, `SENT` only provider, user contact, org recipient. No live without credentials. 

## Gemini provider tests

structured, timeout, retry, `429`, malformed, `max tokens`, no secret, no live. 

## Google tests

existing `GoogleIntegrationServiceTest`,`EncryptionServiceTest`, OAuth state, PKCE, token, scope, GA4, GSC, quota, provider error not zero, freshness, `last...`, no live. 

## Frontend

`typecheck`,`lint`,`Vitest`,`production build`, component, API, approval, responsive, axe, keyboard, focus, screen-reader, contrast, mobile drawer, `Playwright`. 

## E2E scenarios (Final Success Criteria 1-8)

1 real website SEO + actual + evidence. 2 campaign change real + suggestions. 3 approved `createFollowUpTask` real CRM exactly once. 4 scheduled monitoring + real Telegram. 5 manager approve + exactly once. 6 execution recorded + dashboard. 7 restart no lost scheduled + no silent. 8 cross-tenant prevented tested. 

## Verification classification

`PASS`,`FAIL`,`PARTIAL`,`SKIPPED`,`NOT VERIFIED`. `PASS` only executed. Mocked not live. 

## Current baseline

Fresh Phase 1 baseline on 2026-12-05:
- Backend `.\mvnw.cmd -o clean verify`: **FAIL** before tests because the active runtime is JDK 17.0.21.1 and Maven javac rejects `release version 21 not supported`. This is an environment/setup blocker, not a source-test result.
- Frontend `npm run typecheck`: **PASS**.
- Frontend `npm run lint`: **PASS**.
- Frontend `npm test -- --run`: **PASS**, 6 files and 45 tests.
- Frontend production build: **NOT RUN** in this fresh baseline pass.
- Playwright: **NOT RUN** in this fresh baseline pass.

Historical full backend success and Playwright `25 passed + 1 skipped` claims are not reclassified as fresh PASS results. **`docs/TESTING.md` is stale and must be reconciled in Phase 2.** `NOT VERIFIED`: agent/provider integrations.
