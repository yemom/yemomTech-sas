# Phase 1 — Repository Discovery

**Date:** 2026-12-05
**Repository:** `https://github.com/yemom/yemomTech-sas`
**Current branch:** `remediation/zemenayad-professional-web-development-2026-12`
**Current commit:** `7a980a92f0cdf8eb4bb0d27407c5af0698044696`
**Origin main observed:** `origin/main` at `7a980a92f0cdf8eb4bb0d27407c5af0698044696` after `git fetch origin`
**Working tree at start:** preserved; existing uncommitted modifications were not discarded. See “Current working tree” below.
**Phase:** **PHASE 1 ONLY — no implementation has started.**

## 1. Executive discovery summary

YemomBizGrow is an existing **Spring Boot 3.5.16 / Java 21 modular monolith** with **Next.js 16.4.5 / React 19.2 / TypeScript** frontend, **PostgreSQL 17**, **Redis 7**, **Flyway V1–V23**, **JWT + organization RBAC**, **AES-256-GCM credential encryption**, **existing OpenAI-compatible + offline AI**, **Google OAuth/GA4/Search Console**, **WordPress CMS**, **tracking/GTM**, **CRM**, **marketing**, **agency**, **Chapa billing**, **reporting**, **audit**, **email**, and a **Docker/Caddy/GitHub Actions** foundation.

It already has an `AiProvider` abstraction, `AiService`, `OfflineAiProvider`, `OpenAiProvider`, `AiGenerationGuard`, `AiRecommendation`, `Chatbot*`, `AiRecommendationController`, `ChatbotConfigController`, `PublicChatbotController`, and existing organization checks. It does **not** yet have a real structured **AI Operations Manager** agent.

Critical Phase 1 conclusions:

1. **Gemini is not present in source.** The current provider is `OpenAiProvider`, configured with `OPENAI_API_KEY`, `OPENAI_MODEL`, `OPENAI_BASE_URL`, default `gpt-4o-mini`, OpenAI-compatible `/chat/completions`, plus `OfflineAiProvider`. No `GeminiProviderAdapter`, no `GEMINI_API_KEY`, no `GEMINI_MODEL`, no Gemini function-calling contract, and no provider-selection flag for Gemini. A Gemini integration should **extend** `AiProvider` or add an agent adapter; it should not fork a second AI stack.
2. **No AI real-tool execution exists.** `AiProvider.generateRecommendations` returns recommendations, `generateChatReply` returns a string. No JSON-schema tool registry, no `AgentToolRegistry`, no backend tool execution, no model-requested operation, no `getCampaignPerformance` tool exposed to a model, no `createMarketingTask` tool exposed to a model. Current public chatbot can auto-create a CRM lead from visitor contact info and save a message; it is not unrestricted SQL/shell, but it is not an approved agent action model.
3. **OpenAI-compatible recommendation path is already offline-only.** `OpenAiProvider.generateRecommendations(...)` always returns `offlineProvider.generateRecommendations(...)`. `OpenAiProvider.generateChatReply(...)` uses live provider only for chatbot when configured and falls back offline. Offline recommendation metrics come from persisted SEO, leads, and GA4 snapshots, but include hardcoded illustrative recommendation text and one hardcoded `market research` statement in `OfflineAiProvider`. Proposed agent must not carry over fabricated metric statements.
4. **No Telegram Bot API integration.** `CampaignChannel.TELEGRAM`, campaign `utmSource=telegram`, and frontend Telegram hints exist. No `api.telegram.org`, no bot token, no `sendMessage`, no notification center, no notification preferences, no delivery status. No notification infrastructure exists in backend; no Spring event notifications. Email uses SMTP separately. Proposed `AgentNotificationService` should be new but durable.
5. **No durable generic agent/scheduler/outbox/job table.** `@EnableScheduling`, `@EnableAsync`, `@Async` SEO, and two billing `@Scheduled` services exist. `SeoAuditService` fixed async-before-commit via `TransactionSynchronization.afterCommit`, but `SeoAuditRunner` still lacks atomic claiming, lease, retry, stale recovery, unique active audit, atomic result persistence. `DefaultEmailDelivery` has no outbox. Billing scheduled services are billing-specific. **Requirement to add persistent jobs with `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `RETRYING`, idempotency, leases, bounded retries, crash recovery cannot be satisfied by existing scheduler.** A Phase 2 design should choose one reusable `agent_jobs` table; should not add a second unrelated scheduler. Consider separately repairing SEO/email durable jobs under FR/JOB IDs; not a reason to invent Kafka.
6. **CRM has no marketing task/follow-up durable task model.** `Lead`, `LeadActivity`, `LeadActivityType`; no `MarketingTask`, no `FollowUp`, no `nextFollowUpAt`, no `dueAt`, no scheduled reminder, no `TASK` activity type, no `ASSIGNMENT` produced by agent. `getPendingLeads` can map to active `NEW`/unqualified leads, but `getPendingFollowUps`/`scheduleFollowUp` need a new minimal task/follow-up concept or proposed `AgentScheduledJob`, not a fabricated query against nonexistent fields.
7. **Reporting accuracy issue is real.** Current `MarketingCampaignService.getCampaignPerformance` computes `returnOnAdSpendRatio = wonPipeline / spent`, where `wonPipeline` sums `lead.estimatedValueEtb` for `LeadStage.WON`; not verified attributed revenue. `ReportService` emits `wonRevenueEtb`, which is also estimated from `lead.estimatedValueEtb`, while calling it `wonRevenueEtb`; `ConversionEventService.getSummary` sums all event `valueEtb`, not verified purchase revenue. `spentEtb` is manually recorded; no provider-synchronized advertising spend. Proposed agent output must distinguish actual revenue, estimated pipeline, qualified leads, verified purchases, advertising spend, provider-synchronized data, cached vs live data, unknown/unavailable. Do not present current ROAS as verified financial ROAS.
8. **Some Google details are weaker than docs claim.** `GoogleIntegrationService.syncAnalytics` does real GA4 + GSC requests but does not set `lastGa4SyncAt`/`lastGscSyncAt`, does not update those timestamps, partially syncs in same transaction, no durable provider jobs, no quota backoff, no partial-error model, no `URL Inspection`. `GoogleOAuthClient.fetchGa4DailyMetrics` and `fetchGscDailyMetrics` return empty list on provider failure, which could look like no data vs provider error. Current existing `GET /analytics/overview` uses stored snapshots and fills missing daily rows with zeros, and `getOverview` returns empty GSC when `websiteId` is null. Agent must not reuse "zero" as unknown. `GoogleCredential` uses `properties/...` string GA4 property selection. No live Google credentials verified.
9. **Audit-order bug observed in `GoogleIntegrationService`.** `AuditService.record(actorUserId, organizationId, ...)`, but `handleCallback` and `disconnect` call `auditService.record(organizationId, actorUserId, ...)`. Phase 1 does not change code; Phase 2 should add tests and fix if approved.
10. **Docs are stale.** `docs/SYSTEM_ARCHITECTURE.md` still says no outbound HTTP, no AI inference, no analytics, Flyway V1–V7; `docs/MULTI_TENANCY.md` has stale “future” roles/capabilities; `README` says ROAS without clarifying estimated won-pipeline; `docs/TESTING.md` reports old test counts (301/30/25/20 vs the fresh frontend 45-pass result; backend verification is currently blocked by the active JDK 17 environment because the project requires Java 21); `docs/AUTHENTICATION_AND_SECURITY.md` says SMTP simulated/failed and no retry; `docs/API_SPECIFICATION.md` may not match current `/api/v1` controllers. Current source + migrations + tests are authoritative; historical docs preserved.

## 2. Current working tree

Observed `git status --short` at Phase 1 start:

```text
 M .github/workflows/ci.yml
 M backend/src/main/java/com/YemomBizGrow/ai/PublicChatbotController.java
 M backend/src/main/java/com/YemomBizGrow/billing/ChapaClient.java
 M backend/src/main/java/com/YemomBizGrow/seo/SeoAuditService.java
 M docs/ZEMENAYAD_WEB_DEVELOPER_READINESS_REPORT.md
?? docs/ZEMENAYAD_COMPLETE_WEB_DEVELOPER_READINESS_REPORT.md
```

Phase 1 adds only `docs/ai-automation/*`. It does not edit application source, `main`, migrations, dependencies, or unrelated user changes.

## 3. Actual repository structure

- `backend/`: Java 21 + Spring Boot 3.5.16, Maven wrapper, `com.YemomBizGrow`, `src/main/resources`, `db/migration`, JUnit/Mockito/AssertJ/Testcontainers. 291 production Java source files compiled before the Maven compiler rejected the active JDK 17 runtime (`release version 21 not supported`); 23 Flyway migrations. 338 tracked Java source/test files in the earlier discovery count; separate production/test counts should be regenerated in Phase 2.
- `frontend/`: Next.js App Router, React, TS, Tailwind CSS 4, React Query, Zod, reusable `ui`, `components/nav`, `ApplicationLayout`, Vitest, Playwright. 87 tracked TS/TSX files. A fresh `npm run typecheck` and `npm run lint` passed, and `npm test -- --run` passed 45/45 tests. `npm run build` and Playwright were not rerun in this Phase 1 baseline pass; no screenshot/a11y matrix for proposed AI Operations yet.
- `docs/`: architecture, security, tenancy, API, testing, deployment, historical readiness/remediation, CMS/tracking. Historical docs must not be rewritten as if new tests ran.
- `infrastructure/`: Docker backend/frontend, Caddy public/staging, backup, load test, Redis failure drill, provider verification, audit policy. `docker-compose.yml`, `docker-compose.staging.yml`, `.env.example`, `.env.staging.example`, GitHub `ci`, `backend-ci`, `frontend-ci`. No generic agent worker infra yet.
- `AGENTS.md`/`frontend/AGENTS.md`: `frontend/AGENTS.md` says Next.js has breaking changes and instructs reading `node_modules/next/dist/docs`. No root `AGENTS.md` found. No repository-specific AI-agent coding instructions in root. Phase 1 only.

## 4. Existing architecture and module boundaries

```mermaid
flowchart TB
  subgraph Frontend["Next.js frontend"]
    UI[App Router pages + React Query]
    Shell[ApplicationLayout + unified sidebar]
    AuthUI[RequireAuth + session bootstrap]
  end
  subgraph Backend["Spring Boot modular monolith /api/v1"]
    Sec[JWT filter + CurrentUser + AccessControlService + CSRF + CORS]
    AI[AI: AiService + AiProvider + OfflineAiProvider + OpenAiProvider + AiGenerationGuard]
    SEO[SEO: SeoAuditService + SeoAuditRunner + SafeHttpClient + SsrfProtectionService + SeoScoringEngine]
    CRM[CRM: LeadService + LeadRepository + LeadActivity]
    MKT[Marketing: MarketingCampaignService]
    GOOGLE[Google: GoogleIntegrationService + GoogleOAuthClient + EncryptionService + snapshots]
    CMS[CMS: WordPressConnectionService + WordPressContentService + WordPressRestClient + SSRF]
    TRACK[Tracking: TrackingConfigurationService + ConversionEventService + LeadQualifiedEvent]
    REPORT[Reporting: ReportService]
    BILL[Billing: BillingService + ChapaClient + reconciliation + scheduled subscriptions]
    AUDIT[AuditService + AuditLog]
    ORG[Organization + Membership + Agency]
    COMMON[Common security, email, exception, observability]
  end
  subgraph Data["Data"]
    PG[(PostgreSQL + Flyway)]
    REDIS[(Redis)]
  end
  UI --> Sec
  Sec --> ORG
  AI --> SEO
  AI --> CRM
  AI --> MKT
  AI --> GOOGLE
  AI --> PG
  GOOGLE --> PG
  GOOGLE -.->|HTTPS| GOOGLEAPI[Google APIs]
  CMS -.->|HTTPS SSRF-safe| WP[Customer WordPress]
  TRACK --> CRM
  TRACK --> PG
  MKT --> CRM
  REPORT --> PG
  BILL -.->|HTTPS webhook/verify| CHAPA[Chapa]
  COMMON -.->|SMTP| MAIL[SMTP]
  AI -.->|OpenAI-compatible HTTPS| LLM[Currently OpenAI-compatible provider]
  Sec --> PG
  Sec --> REDIS
  AI --> REDIS
  Backend --> PG
  Backend --> REDIS
```

No new agent package exists. Proposed package `com.YemomBizGrow.agent` in Phase 2.

## 5. Existing AI capabilities (actual, not target)

- `GET /api/v1/organizations/{organizationId}/ai/recommendations`, `POST .../generate`, `PATCH .../{recommendationId}/status`.
- `GET/PUT /api/v1/organizations/{organizationId}/chatbot/config`.
- `POST /api/v1/public/chat/{organizationSlug}` public chatbot.
- `AiService.generateRecommendations`: `ORG_VIEW`, `AiGenerationGuard`, rate limit 20/hour org, one active generation per org, persisted `AiRecommendation`, `AI_RECOMMENDATIONS_GENERATED`, `AI_GENERATION_FAILED`.
- `AiService.generateRecommendationsInternal`: actual website list, latest completed SEO, `totalLeads`, `wonLeads`, GA4 `AnalyticsTotals`, provider, save.
- `OpenAiProvider`: `app.ai.openai.*`, OpenAI `/chat/completions`, `max_tokens=500`, `timeout=15s`, `connectTimeout=5s`, no retries, `Content used to improve...` not verified in repo; safety preamble, untrusted FAQ in separate user message, bounded FAQ 4000 + incoming 8000 + last-10 history, offline fallback. **No structured schema validation.** `root.path("choices").get(0)...` no empty check; no max output size. No usage tracking/cost tracking. `temperature=0.5`.
- `OfflineAiProvider`: deterministic rules from actual `SeoAudit`, counts, `AnalyticsTotals`, org name/industry, and some generic/hardcoded recommendation text. It doesn't fabricate campaign revenue but can overstate benefit; proposed agent must remove/qualify hardcoded benefits.
- Chatbot persistence `chatbot_conversations`, `chatbot_messages`, `chatbot_configs`; per-org scoped. Public chatbot layered rate limit `AiGenerationGuard`, `ClientIpResolver`, no authenticated actor, can create lead; `PURCHASE`/`QUALIFIED_LEAD` server-authoritative tracking is separate.
- `AiSecurityTest` covers prompt injection, tenant isolation, offline recommendations, no `AiSecurityTest` Gemini tool execution. No Gemini live verification.
- No `Google Calendar`, no `Telegram`, no notification center, no Gemini.

## 6. Reusable business services mapped to proposed tools

| Proposed tool | Actual reuse in Phase 2 | Current gap |
|---|---|---|
| `getCampaignPerformance` | `MarketingCampaignService.getCampaignPerformance`, `MarketingCampaignRepository`, `LeadRepository`, `ConversionEventService`, `ReportService` | Current ROAS estimated; no date range/no verified revenue/provider-spend provenance; `ANALYTICS_VIEW`; no agent wrapper. |
| `getSEOAudit` | `SeoAuditService.getAudit/listIssues/listCrawledPages`, `SeoAuditRepository`, `SeoAudit` | `WEBSITE_VIEW`; org+website+audit scoped; no agent output schema; `PENDING/RUNNING` handling. |
| `getOrganicSearchMetrics` | `GoogleIntegrationService.getOverview`, `GoogleSearchConsoleSnapshotRepository`, `GoogleOAuthClient.fetchGscDailyMetrics`, existing GSC snapshots | `ANALYTICS_VIEW`, org+website; snapshots; no live-status distinction; no URL Inspection; provider empty-on-error; no freshness update. |
| `getWebsiteOverview` | `WebsiteService`, `OrganizationService`, `SeoAuditService`, `GoogleIntegrationService`, `ReportService`, `LeadService` | `WEBSITE_VIEW` + per subcall permissions; no one composite service; no provider-freshness envelope. |
| `getConversionSummary` | `ConversionEventService.getSummary/getFunnel`, `TrackingEventRepository`, `VisitorAttribution` | `CONVERSION_VIEW`; no verified purchase split; value not validated as revenue; no agent schema. |
| `getPendingLeads` | `LeadService.listLeads`, `LeadRepository`, `LeadStage`, `LeadStatus`, `LeadActivityRepository` | `LEAD_MANAGE`; no dedicated `PENDING` status; semantic mapping must be explicit (`NEW`/not won/lost/no recent activity). |
| `getPendingFollowUps` | `LeadActivity`, `LeadActivityType`, `LeadService.addActivity`, `LeadService.listActivities` | **No due date/task model**; proposed task entity + query. |
| `getMarketingReports` | `ReportService.generateComprehensiveReport`, `exportReportCsv`, `MarketingCampaignService`, `ConversionEventService`, `GoogleIntegrationService` | `ANALYTICS_VIEW`; fixed 30d for report; no agent date range; accuracy caveats above. |
| `getRecentOperationalEvents` | `AuditService.listByOrganization`, `AuditLog`, `LeadActivity`, `CmsSyncLog`, `PaymentTransaction`, `BillingHistory`, `TrackingEvent`, `SeoAudit`, `GoogleConnectionStatus` | `ORG_VIEW`; no unified event query; audit fire-safe; `AuditAction` enum currently no agent actions. |
| `createMarketingTask` | `LeadService.addActivity`, `MarketingCampaign`, `AuditService`; no `MarketingTask` | **No marketing task repository**; `LEAD_MANAGE`/campaign permission needs mapping; new table if task semantics approved. |
| `createFollowUpTask` | `LeadService`, `LeadActivity`, `MembershipService`, `requireActiveMember` | `LEAD_MANAGE`; no scheduled due date; proposed follow-up task. |
| `generateClientReport` | `ReportService.generateComprehensiveReport`, `exportReportCsv`, `Permission.ANALYTICS_VIEW`, `AuditService` | `ANALYTICS_VIEW`; no `GeneratedReport` table/artifact in current `reporting`; no template/version; accuracy caveats. |
| `scheduleFollowUp` | `AgentScheduledJob` + proposed follow-up task + `LeadService` | **No current scheduled follow-up**; `LEAD_MANAGE`; needs durable job. |
| `scheduleOperationalReminder` | proposed `AgentScheduledJob`, `AgentNotificationService`, `Permission.ORG_UPDATE`/operations permission | **No current notification**; no reminder entity. |
| `sendApprovedTelegramNotification` | `AgentNotificationService`, `TelegramBotAdapter`, `AuditService`, notification preferences | **No Telegram Bot API**; no approval entity. |
| `createSEOImprovementPlan` | `OfflineAiProvider`, `SeoIssue`, `SeoScoringEngine`, `LeadService`, `MarketingCampaign`, proposed `MarketingTask` | **No SEO plan artifact**; `SEO_MANAGE` + optional task creation approval. |

## 7. Existing frontend capabilities

Existing routes include `/workspace`, `/workspace/ai`, `/workspace/websites`, `/workspace/leads`, `/workspace/campaigns`, `/workspace/analytics`, `/workspace/tracking`, `/workspace/conversions`, `/workspace/reports`, `/workspace/cms`, `/workspace/agency`, `/workspace/members`, `/workspace/invitations`, `/workspace/audit-logs`, `/workspace/billing`, `/workspace/settings`, plus WordPress pages. **No `/workspace/agent*`, no `/workspace/ai-operations*`, no Recommendation Center, Approval Center, Automation Scheduler, Execution History, Notification Center.** Current `workspace/ai` has recommendations + chatbot config + test chat. React Query hooks + Zod schemas + `currentOrg`, `can`, `ApplicationLayout`, `AppSidebar`, `MobileSidebarDrawer`, role-filtered `NAVIGATION_SECTIONS`, `PageResponse`, `Pagination`, `ErrorCallout`, `EmptyState`, `PageLoader`. No agent UI. No screenshots for proposed views. No new frontend `VIEWER` backend-role parity in frontend `MembershipRole`, no `MEMBER_MANAGE` in frontend type list though backend has it.

## 8. Existing background processing

- `@EnableScheduling`, `@EnableAsync`.
- `SeoAuditRunner.executeAuditAsync` `@Async`, `SeoAuditService.afterCommit`.
- `ScheduledSubscriptionService` `@Scheduled`, `@Transactional`, `@Version`, `@Lock`, idempotent-ish.
- `PaymentReconciliationService` `@Scheduled`, `@Transactional` in `BillingService.reconcileTransaction`, `@Lock`, retryCount, `MAX_RETRIES=8`, no full lease.
- Billing `@Version`, `PaymentTransaction.version`, `idempotencyKey`, unique `txRef`.
- No durable `@Async` queue; no `TransactionalEventListener` provider queue; no outbox; no agent job.
- No SMTP retry; no email `PENDING/PROCESSING/SENT/FAILED`.

## 9. Existing security controls

JWT `JWT_SECRET`, `AuthenticatedUser`, `CurrentUser`, `AccessControlService.requirePermission`, `Permission`, `MembershipRole`, `MembershipStatus`, `OrganizationStatus`, org-scoped repository methods, no `X-Org-Id`, no org id trusted from model, no global admin in org role, backend re-read membership per operation, CSRF double-submit, secure cookies, CORS exact, startup validation, no secrets in `NEXT_PUBLIC`, no unrestricted DB/shell, `AuditService` secret scrubbing + fire-safe, `RequestTraceFilter traceId`, rate limits Redis + degraded, `AiGenerationGuard`, `PublicChatbot` limits, `SsrfProtectionService`, `SafeHttpClient`, `WordPressUrlValidator`, AES-256-GCM `EncryptionService`, Google single-use PKCE state, WordPress encrypted application password, `SPRING_PROFILES_ACTIVE` production strict, `@Valid` DTOs, global error handler. 

**Proposed agent adds no new trust source.** `organizationId` in tool args must be ignored/rejected; resolve from `CurrentUser` + requested safe resource id + `AccessControlService`; revalidate resource ownership; revalidate actor still active; `Actor` cannot approve own action; model cannot set permissions; no direct SQL; no shell; no raw secrets in prompt; no provider `organizationId` authority; `@Transactional` short; no HTTP in DB tx; idempotency.

**Limitations:** docs `ADR-0005` outdated no-outbound; no full exhaustive endpoint matrix; no external pen test; `AuditService` can swallow audit failure; no agent audit; public tracking no signed public key design yet.

## 10. Existing integrations

- **Existing Google OAuth:** `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`; OAuth `openid email`; GA4 readonly `https://www.googleapis.com/auth/analytics.readonly`; GSC readonly `https://www.googleapis.com/auth/webmasters.readonly`; offline access; PKCE S256; single-use state 15m; encrypted access/refresh; per org+website; disconnect; token refresh; `GoogleOAuthClient`; not live verified. No extra scope requested for agent because existing read-only sufficient; no GA4 admin; no Google Calendar. No Google Site Kit.
- **GA4:** `analyticsdata.googleapis.com/v1beta`, `runReport`, sessions/totalUsers/screenPageViews/bounceRate; `analyticsadmin.../accountSummaries`; snapshots `google_analytics_snapshots`; no `URL Inspection`. Live not verified.
- **GSC:** `webmasters/v3`, `searchAnalytics/query`, `sites`, snapshots; no `searchconsole.googleapis.com/v1/urlInspection/index:inspect`. Live not verified. `GSC` data docs: OAuth readonly/webmasters; quotas not implemented; current rowLimit 1000.
- **GTM:** `TrackingConfiguration`, `GtmIdValidator`, `TrackingProvider`, `Consent`, dataLayer, `gtm-loader`, `ConversionEventService`, `TrackingEvent`, `VisitorAttribution`, `LeadQualifiedEvent`, no Telegram. Live not verified.
- **WordPress:** `WordPress*`, `CmsConnection`, `CmsSyncLog`, `WordPressRestClient`, `WordPressUrlValidator`, `EncryptionService`, `WordPressProperties`, WordPress REST; no live verified; no Site Kit. 
- **Chapa:** `ChapaClient`, `BillingService`, `PaymentTransaction`, reconciliation, scheduled; no agent spending tools; no advertising changes; no real sandbox verification in Phase 1. No Google Ads/Meta.
- **SMTP:** `DefaultEmailDelivery`, `EmailDelivery`, `LoggingInvitationDelivery`, `DevInvitationDelivery`, `UserTokenService`; not used for agent notifications; no Telegram. 
- **AI provider currently:** OpenAI-compatible + offline, no Gemini. No real external `Google Calendar`.

## 11. Existing tests reusable for proposed agent

`AiSecurityTest`, `AiServiceTest`, `OfflineAiProviderTest`, `ModuleIsolationIT`, `TenantIsolationIT`, `OrganizationConcurrencyIT`, `TrackingAndConversionIT`, `ConversionEventServiceTest`, `MarketingCampaignServiceTest`, `ReportServiceTest`, `LeadServiceTest`, `Seo*`, `Ssrf*`, `GoogleIntegrationServiceTest`, `EncryptionServiceTest`, `WordPress*`, `Chapa*`, `Billing*`, `ScheduledSubscriptionServiceTest`, `PaymentReconciliationService`, `StartupValidatorTest`, `ProductionProfileIT`, `audit-policy.test.mjs`, `verify-providers.test.mjs`, frontend `permissions.test.ts`, `schemas.test.ts`, `api-base`, `gtm-loader.test.ts`, Playwright `ai-chatbot`, `multi-tenant-isolation`, `vertical-slice`, `seo-audit`, `crm-leads`, `wordpress-cms`. 

**Missing:** Gemini adapter tests, tool registry, schema validation, tool permission, agent approval, idempotency, durable jobs, cross-tenant agent, Telegram, notification, scheduler recovery, ROAS provenance, end-to-end agent scenarios, responsive AI Operations screenshots, accessibility. Phase 1 only.

## 12. Proposed components and affected files (not created)

`com.YemomBizGrow.agent` `AgentOrchestratorService`, `AgentContextService`, `AgentToolRegistry`, `AgentExecutionService`, `AgentApprovalService`, `AgentSchedulerService`, `AgentNotificationService`, `AgentAuditService`, `GeminiProviderAdapter`, `AgentProviderAdapter`, `AgentTool`, `AgentToolExecution`, `AgentActionProposal`, `AgentApproval`, `AgentScheduledJob`, `AgentExecutionAttempt`, `AgentConversation`, `AgentMessage`, `MarketingTask`, `FollowUp`, `GeneratedReport`, `TelegramBotAdapter`, `NotificationPreferences`, proposed `AgentController`, `AgentNotificationController`, `agent.dto.*`. Reuse `AiService`, `AiProvider`, `Permission`, `AccessControlService`, `AuditService`, `LeadService`, `MarketingCampaignService`, `ReportService`, `SeoAuditService`, `GoogleIntegrationService`, `WordPress*`, `ConversionEventService`, `BillingService`, `PageResponse`, `Pagination`, `Organization`, `Membership`, `User`, `CurrentUser`, `EncryptionService`, `StartupValidator`, `SecurityControlMetrics`, `RequestTraceFilter`, `AiGenerationGuard`, `GlobalExceptionHandler`, frontend `ApplicationLayout`, `ui`, `React Query`, `Zod`, `lib/api`. No duplicate CRM/SEO/campaign/reporting/organization modules. See `02`, `05`, `06`, `08`.
