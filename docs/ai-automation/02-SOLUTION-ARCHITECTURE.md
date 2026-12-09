# Phase 1 — Solution Architecture

**Status:** Design only. **No code, migration, dependency, behavior change, or external action has been performed.** Extend existing modular monolith. 

## 1. Architectural goals

Controlled agent loop; real backend services; no unrestricted model; deterministic metrics; tenant safety; human approval; durable jobs; no duplicate; honest external status; audit; no second architecture. Reuse `AiService`, `AiProvider`, `OpenAiProvider`, `OfflineAiProvider`, `AiGenerationGuard`, `AiRecommendation`, `Chatbot*`, `Permission`, `AccessControlService`, `AuditService`, `LeadService`, `MarketingCampaignService`, `ReportService`, `SeoAuditService`, `GoogleIntegrationService`, `WordPress*`, `ConversionEventService`, `BillingService`, `CurrentUser`, `Organization`, `Membership`, `PageResponse`, `Pagination`, `Pagination.of`, `GlobalExceptionHandler`, `EncryptionService`, `RequestTraceFilter`, `StartupValidator`, `SecurityControlMetrics`, frontend `ApplicationLayout`, `ui`, React Query, Zod. `GeminiProviderAdapter` added only Phase 2; no duplicate CRM/SEO/marketing/reporting/org. No Kafka. 

## 2. High-level architecture (Mermaid)

```mermaid
flowchart TB
  subgraph Client["Next.js AI Operations workspace"]
    Chat[Agent Chat]
    Rec[Recommendation Center]
    Appr[Approval Center]
    Sched[Automation Scheduler]
    Hist[Execution History]
    Notif[Notification Center]
    Dash[SEO / Campaign / Lead dashboards]
  end
  subgraph Edge["Spring Security /api/v1"]
    JWT[JwtAuthenticationFilter]
    CSRF[CSRF + CORS + rate limits]
    Trace[RequestTraceFilter]
  end
  subgraph Agent["com.YemomBizGrow.agent"]
    Orch[AgentOrchestratorService]
    Ctx[AgentContextService]
    Reg[AgentToolRegistry]
    Exec[AgentExecutionService]
    Approval[AgentApprovalService]
    Scheduler[AgentSchedulerService]
    Notify[AgentNotificationService]
    Aud[AgentAuditService]
    Gem[GeminiProviderAdapter]
    Tele[TelegramBotAdapter]
  end
  subgraph Biz["Existing services (authoritative)"]
    SEO[SeoAuditService]
    CRM[LeadService]
    MKT[MarketingCampaignService]
    REP[ReportService]
    GOOG[GoogleIntegrationService]
    CONV[ConversionEventService]
    CMS[WordPress services]
    AUTH[AccessControlService + Membership]
    BILL[BillingService]
  end
  subgraph Data["PostgreSQL + Redis"]
    PG[(Existing tables + minimal agent tables + outbox/jobs)]
    RD[(Redis atomic rate limits + leases optional)]
  end
  subgraph External["External providers"]
    GEMINI[Gemini API]
    TELEGRAM[Telegram Bot API]
    GOOGLE[Google APIs]
    WP[WordPress]
    CHAPA[Chapa]
    SMTP[SMTP]
  end
  Client --> Edge --> Orch
  Orch --> Ctx --> AUTH
  Orch --> Reg --> Exec --> Biz
  Orch <--> Gem
  Exec --> Approval
  Exec --> PG
  Approval --> PG
  Scheduler --> PG
  Scheduler --> Orch
  Notify --> Tele --> TELEGRAM
  Notify --> PG
  Aud --> PG
  AUTH --> PG
  AUTH --> RD
  SEO --> PG
  GOOG --> PG
  GOOG -.-> GOOGLE
  CMS -.-> WP
  BILL -.-> CHAPA
  SMTP -.->|email| PG
  Gem -.-> GEMINI
```

**Model is not backend.** Backend enforces lifecycle; not model. 

## 3. Logical components (suggestions not mandatory class names)

- `AgentOrchestratorService`: loop max iterations/tool calls/time; safe fallback; no hidden async. 
- `AgentContextService`: authenticated user/org + permissions + safe bounded data. 
- `AgentToolRegistry`: explicit registry schemas; per-user tool visibility; no reflection to arbitrary service. 
- `AgentExecutionService`: schema validation; reauthorization; resource check; risk; idempotency; call existing service; verify; persist; errors. 
- `AgentApprovalService`: proposal; hash; approve/reject; expiry; single-use; actor; org; no self-approval; no payload change. 
- `AgentSchedulerService`: schedules on durable job table; claiming; lease; retry. 
- `AgentNotificationService`: persistent notification + provider delivery; `TelegramBotAdapter`; no fake success. 
- `AgentAuditService`: meaningful action + existing `AuditService`; `AgentExecutionAttempt`. 
- `GeminiProviderAdapter`: Gemini server-side; structured output; no secrets; no direct tools to Gemini executing; output untrusted. 
- `AgentProviderAdapter`: abstraction allowing existing `AiProvider`, Gemini, offline fallback. 

## 4. Frontend architecture

Reuse `ApplicationLayout`, unified sidebar, `ApplicationHeader`, `BreadcrumbNavigation`, `AppSidebar`, `MobileSidebarDrawer`, `ApplicationProvider`, `RequireAuth`, `useAuth`, `currentOrg`, `can`, `PageResponse`, `Pagination`, `useQuery/useMutation`, `z`, `ui`. Add `frontend/src/app/workspace/agent/*` or `/workspace/ai-operations/*`, `frontend/src/components/agent/*`, `frontend/src/lib/api/agent-*`, nav `AI Operations` group if Phase 2. `ApplicationLayout` global `/workspace`; no second shell; backend authoritative. Mobile a11y. No fake data. Routes proposed in `06`. 

## 5. Backend package architecture

`com.YemomBizGrow.agent`; DTO; `agent` reuses common. `AgentController`, `AgentNotificationController`, `AgentScheduledJob`. No entities crossing wire. Constructor injection. `@Transactional` short. `@Async` not sole reliability. `@Scheduled` only triggers durable claims, not sole reliability. `@Version`, DB unique, `@Lock`, `TransactionSynchronization.afterCommit`. `spring-data-redis` atomic. `spring-boot-starter-mail` existing. No new dependency P0 unless Phase 2 reviewed. 

## 6. Persistence design

See `05-DATABASE-AND-API-DESIGN.md`. Minimum reuse. `V24__agent_*` future; **not added in Phase 1**. No historical migration edits. 

## 7. AI tool execution sequence (Mermaid)

```mermaid
sequenceDiagram
  actor User
  participant FE as Next.js
  participant API as AgentController
  participant SEC as CurrentUser + AccessControlService
  participant ORCH as AgentOrchestratorService
  participant GEM as GeminiProviderAdapter
  participant REG as AgentToolRegistry
  participant VAL as Schema Validator
  participant EXEC as AgentExecutionService
  participant APPR as AgentApprovalService
  participant SVC as Existing business service
  participant DB as PostgreSQL
  participant NOT as AgentNotificationService
  participant AUD as AgentAuditService

  User->>FE: request
  FE->>API: authenticated request
  API->>SEC: require user + org + permission
  SEC-->>API: actor + safe org context
  API->>ORCH: request + conversation id
  ORCH->>SEC: re-resolve org + revalidate permission
  ORCH->>GEM: system policy + bounded authorized data + allowed tool schemas
  GEM-->>ORCH: structured response / tool proposal (UNTRUSTED)
  ORCH->>REG: tool name lookup
  ORCH->>VAL: validate schema + reject unknown/extra org ids
  VAL-->>ORCH: valid typed args
  ORCH->>EXEC: classify risk
  alt read-only
    EXEC->>SEC: reauthorize actor + org + resource
    EXEC->>SVC: call existing read service
    SVC->>DB: org-scoped query
    SVC-->>EXEC: real data + freshness/source
    EXEC->>GEM: optional bounded result synthesis
    EXEC->>DB: persist execution + attempts
    EXEC->>AUD: record
  else sensitive action
    EXEC->>APPR: create immutable proposal (hash)
    APPR->>DB: persist PENDING proposal
    ORCH-->>FE: pending approval + exact action + evidence
    User->>FE: explicit approve/reject (separate request)
    FE->>API: approve proposal id
    API->>SEC: reauthorize actor + permission
    APPR->>APPR: verify actor, org, expiry, not AI, not reused, hash unchanged
    APPR->>EXEC: authorize execution
    EXEC->>SEC: reauthorize + revalidate resource
    EXEC->>SVC: execute existing authorized service
    SVC->>DB: transaction
    SVC-->>EXEC: provider/service result
    EXEC->>SVC: verify result / fetch final state
    EXEC->>DB: persist COMPLETED or FAILED + attempts + idempotency
    EXEC->>AUD: record
    EXEC->>NOT: notify if requested + permitted
  end
  ORCH-->>FE: structured response; EXECUTED_ACTION only if verified
```

## 8. Approval lifecycle (Mermaid)

```mermaid
stateDiagram-v2
  [*] --> PROPOSED
  PROPOSED --> PENDING_APPROVAL: sensitive action
  PROPOSED --> EXECUTING: read-only or pre-approved low-risk? default no sensitive auto
  PENDING_APPROVAL --> APPROVED: authorized actor explicit approve; hash matches
  PENDING_APPROVAL --> REJECTED: user reject
  PENDING_APPROVAL --> EXPIRED: TTL
  PENDING_APPROVAL --> CANCELLED
  PENDING_APPROVAL --> PENDING_APPROVAL: edit requires new proposal; old invalidated
  APPROVED --> EXECUTING
  APPROVED --> EXPIRED
  EXECUTING --> COMPLETED: verified
  EXECUTING --> FAILED: permanent/unverified
  EXECUTING --> RETRYING: transient
  RETRYING --> EXECUTING: bounded
  RETRYING --> FAILED
  COMPLETED --> [*]
  REJECTED --> [*]
  EXPIRED --> [*]
  CANCELLED --> [*]
  FAILED --> [*]
```

Approval can never be created by model; `approvedByUserId` server-side; `approvedAt`; exact org + action + payload hash; no `organizationId` trusted. No payload modification after approval; new proposal required. Default self-approval disallowed. `APPROVED` not provider success; `COMPLETED` only verified. 

## 9. Durable scheduled automation (Mermaid)

```mermaid
flowchart LR
  API[Create schedule] --> DB[(agent_jobs)]
  DB --> TRIGGER[@Scheduled trigger only]
  TRIGGER --> CLAIM[Atomic claim FOR UPDATE SKIP LOCKED / lease]
  CLAIM --> WORKER[Worker]
  WORKER --> CTX[Re-resolve user + active membership + permission + org]
  CTX --> RUN[Execute bounded workflow]
  RUN --> VERIFY[Verify result]
  VERIFY --> COMPLETED[COMPLETED]
  RUN -- transient --> RETRYING[RETRYING + backoff jitter]
  RETRYING --> CLAIM
  RUN -- permanent --> FAILED[FAILED]
  WORKER -- crash --> LEASE[Lease expires]
  LEASE --> CLAIM
  COMPLETED --> NOTIFY[Optional notification]
```

Statuses `PENDING`,`PROCESSING`,`COMPLETED`,`FAILED`,`RETRYING`. `@Scheduled` cannot be only source of truth. No in-memory queue. No losing job on restart. Persistent `organizationId`, `userId`, `jobType`, `payload`, `idempotencyKey`, `scheduledAt`, `nextRunAt`, `leaseOwner`, `leaseExpiresAt`, `attempts`, `maxAttempts`, `lastError`, `createdAt`,`updatedAt`. Existing scheduled billing not replaced. Existing `@Async` SEO repaired separately, not reused as agent durability. 

## 10. Failure recovery (Mermaid)

```mermaid
flowchart TB
  F[Failure] --> C{Classification}
  C -- transient provider/network/lease --> R[RETRYING bounded backoff jitter]
  C -- permanent auth/schema/permission/not found --> FAILED
  C -- unknown provider response --> R
  R --> MAX{max attempts?}
  MAX -- no --> CLAIM
  MAX -- yes --> FAILED
  F --> NO[not mark COMPLETED / SENT / EXECUTED_ACTION]
  F --> A[audit + safe structured log + metric]
  CRASH[worker crash] --> LEASE[lease expiry stale recovery]
  LEASE --> CLAIM
```

## 11. Security architecture

- `CurrentUser.require`, authenticated `actorUserId`, no model-supplied actor. 
- organization id resolved server-side; `AccessControlService.requirePermission` each tool + each approval + each execution + scheduled rerun. 
- active membership + not archived + role + `Permission`. 
- agency: existing `AgencyAccessLevel`, `AgencyRelationshipStatus`, client approval; no read-only escalation. 
- `organizationId` field in Gemini args rejected/ignored; `websiteId`,`campaignId`,`leadId`,`auditId`,`websiteSlug`,`telegramChatId`,`googlePropertyId`,`gscSiteUrl`,`wordPress...` revalidated org-scoped. 
- `readOnly` vs `sensitive`; default sensitive. 
- no SQL tool, no shell tool, no arbitrary URL fetch outside SSRF; no raw repository; no provider secret. 
- prompt injection; retrieved content untrusted; no tool instructions from content. 
- no `NEXT_PUBLIC_*GEMINI*`, `TELEGRAM*`. 
- `EncryptionService` for secrets; no secret logs. 
- no auto ad spend, no auto external message, no CMS publish unless approved. 
- rate limit `AiGenerationGuard` + new agent per-user/org + Telegram limits. 
- append-only-ish `AgentExecution` + `AuditService`; no fake success. 

## 12. Provider architecture

`AiProvider` existing; `OpenAiProvider`; `OfflineAiProvider`; proposed `GeminiProviderAdapter`. `app.ai` currently `openai`. `app.agent` proposed separate no secret in frontend. Pinned `GEMINI_MODEL`, no `latest`. Timeout/retry/`max tokens`, `temperature`, structured output, schema, no invented. Gemini official function calling says **model returns calls, application executes**. `get*` + `create*` not handed raw DB. 

**Current no Gemini.** No live claim. OpenAI-compatible recommendation currently offline. 

## 13. Integrations

Gemini; Telegram; existing Google OAuth/GA4/GSC; existing WordPress; existing Chapa only no agent payment; SMTP + durable email requirement; optional Calendar not P0. No Google Ads/Meta. No Google Site Kit. No second CMS. 

## 14. Conversation/action persistence

`agent_conversations`,`agent_messages`,`agent_executions`,`agent_action_proposals`,`agent_approvals`,`agent_jobs`,`agent_execution_attempts`, proposed `agent_notifications`. Content stored as data; secrets not stored; org scoped. Not all tables mandatory if reuse; no duplicate `audit_logs`. 

## 15. Auditing and observability

`AgentAuditService` + `AuditService`; `AuditAction` extend Phase2. `X-Trace-Id`, `traceId`, `executionId`, `jobId`, `approvalId`, `idempotencyKey`, actor, org, tool, sanitized args/result, `Micrometer`, `SecurityControlMetrics`. No tokens/credentials/full conversations unnecessarily. 

## 16. Reliability and transaction boundaries

Short DB tx; no Gemini/Telegram/Google/WordPress HTTP in DB tx; provider outside; revalidate after; unique; `@Version`; `@Lock`; `afterCommit`. No silent `catch`. No `AuditService` fire-safe treatment for agent audit? use `AgentAuditService`, not existing fire-safe only. 

## 17. Deployment configuration (not implemented)

Follow `application.yml`/`.env.example`. `app.agent.*`. `GEMINI_API_KEY`,`GEMINI_MODEL`,`TELEGRAM_BOT_TOKEN`,`TELEGRAM_DEFAULT_CHAT_ID`,`AGENT_ENABLED`,`AGENT_MAX_TOOL_CALLS`,`AGENT_MAX_EXECUTION_SECONDS`,`AGENT_APPROVAL_REQUIRED`. `AGENT_ENABLED=false`, approval true. Reuse `OPENAI_*`, `ENCRYPTION_KEY`,`JWT_SECRET`, `CORS`, `spring.mail`, existing Google. `StartupValidator` production. Not add names blindly. Not commit real. `Phase 2`. 

## 18. Rollout (Phase 2 only after approval)

Feature flag, P0 read tools first, no sensitive auto, approvals, Telegram disabled default, scheduler disabled default, e2e, no production enable. No new external provider in P0 besides Gemini/Telegram design; Gemini can be `NOT VERIFIED`. 

## 19. Not in Phase 1

No code, no tables, no migrations, no deps, no routes, no env changes, no tests added, no external calls to send, no email, no production, no merge/push.
