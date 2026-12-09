# Phase 1 — Implementation Roadmap

**Phase 1 only. No implementation started.** Phase 2 only after explicit user confirmation Kidus approved design. 

## Phase 0 baseline

Fetch `main`, preserve worktree, record commit, `git status`, `AGENTS`, run `mvnw clean verify`, `npm ci`, typecheck, lint, test, build, current tests, no app changes. Re-read SRS. Reconcile docs. No secrets. 

## P0 — Essential (first release; implement only after approval; no promises)

1. Repository discovery + approved SRS/architecture. 
2. **GeminiProviderAdapter** server-side + existing `AiProvider` + offline/OpenAI preserve + structured output + no secret. 
3. `AgentOrchestratorService`,`AgentContextService`,`AgentToolRegistry`,`AgentExecutionService`,`AgentApprovalService`,`AgentAuditService`,`AgentSchedulerService`,`AgentNotificationService`. 
4. **Organization-scoped context retrieval + permission recheck.** 
5. **Controlled structured tool execution.** 
6. Read-only `getCampaignPerformance`,`getSEOAudit`,`getOrganicSearchMetrics` (+`getOrganicSearchPerformance` alias decision),`getPendingLeads`,`getPendingFollowUps`,`getConversionSummary`,`getWebsiteOverview`,`getMarketingReports`,`getRecentOperationalEvents`,`getLeadPipeline`. 
7. **SEO performance analysis** + actual + no fabricated + no CWV claim. 
8. **Campaign performance analysis** + accurate revenue/pipeline/spend + no ROAS overclaim. 
9. **Recommendation generation** + evidence. 
10. **Human approval** + immutable + expiry + no AI self + no auto sensitive. 
11. **`createMarketingTask`**,`createFollowUpTask`,`scheduleFollowUp`,`scheduleOperationalReminder`,`createSEOImprovementPlan`,`generateClientReport`. 
12. **`sendApprovedTelegramNotification`** + `TelegramBotAdapter` + durable. 
13. **Telegram notifications** + no fake. 
14. **Audit history** + `AgentExecution`. 
15. **Durable jobs** `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING` + lease + idempotency + retry + recovery + **also repair durable SEO + email**. 
16. **Frontend AI Operations** 10 views + no fake + a11y + responsive. 
17. **Tests + security + live verification.** 
18. **Docs.** 

## P1 — High value

- Proactive scheduled monitoring `Daily SEO`,`Campaign`,`Lead`,`Weekly Client Report`,`Telegram Alert`. 
- `scheduleOperationalReminder`,`scheduleFollowUp`,`getPendingFollowUps`. 
- Weekly `generateClientReport`. 
- `createSEOImprovementPlan`. 
- job retry management + `RETRYING`, stale recovery, metrics. 
- responsive + accessible polish. 
- Google live verification + `lastGa4SyncAt`,`lastGscSyncAt`,`URL Inspection`, no empty-on-error, no quota. 
- `getOrganicSearchMetrics` live vs cached. 
- Gemini live. 
- Telegram live. 
- **transactional email outbox** + SMTP prod + no simulated. 
- **SEO durable outbox** + unique active + lease + retry + atomic. 
- **ROAS actual revenue + provider spend**. 
- `MarketingTask` + `FollowUp`. 
- `GeneratedReport`. 

## P2 — Optional

Google Calendar optional real; additional automation templates; advanced anomaly; `schedule...`, no extra external; no ad spend automation. 

## Dependencies + acceptance per phase

P0 depends on baseline + schema + auth + tools + approval + durable jobs + audit. P1 depends on P0. P2 after. No feature promise. `NOT VERIFIED`. 

## Acceptance checklist

`mvnw verify`,`npm...`, security, cross-tenant, schema, approval, idempotency, restart, external honest, no fake, UI, live separate. 
