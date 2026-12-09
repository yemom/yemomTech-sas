# Software Requirements Specification — YemomBizGrow AI – Autonomous Digital Marketing Operations Manager

**Phase:** 1 documentation only. **No implementation started.** **Version:** 1.0. **Date:** 2026-12-05. **Requirement stability:** stable IDs; do not renumber. **Statuses in docs:** PASS/FAIL/PARTIAL/SKIPPED/NOT VERIFIED used only for verification; this SRS does not claim implementation.

## 1. Executive summary

Extend existing YemomBizGrow with a controlled AI Operations Manager for digital marketing agencies and SMEs. It retrieves authorized real data, applies deterministic business rules, uses Gemini for reasoning and **structured tool selection**, creates evidence-backed recommendations/action plans, executes only backend-approved tools, asks human approval for sensitive actions, persists a durable job/audit trail, sends proactive notifications incl. Telegram, schedules recurring monitoring, verifies execution, recovers safely. **Not an unrestricted autonomous agent; no fake metrics; no silent success.**

## 2. Problem statement

Current AI is recommendation + chatbot + offline provider + OpenAI-compatible provider. It cannot perform the operational loop. Data/marketing/SEO signals are scattered across SEO, CRM, campaign, Google, tracking, reports, CMS. Managers need real monitoring + low-risk task automation + approvals + notifications + audit + recovery. Current ROAS can use estimated pipeline; email/SMTP can simulate; durable SEO/email jobs incomplete; no Gemini/Telegram/notification/agent. 

## 3. Proposed solution

Add `com.YemomBizGrow.agent` inside existing modular monolith. Gemini only proposes; **backend validates, authorizes, executes** existing services. A durable `agent_jobs` model + `agent_executions` + `agent_action_proposals` + `agent_approvals` + attempts + idempotency. Agent conversations persisted. Deterministic metrics. Gemini offline fallback? **No fake tool execution**: offline provider cannot invent tool execution; can produce recommendations only with source. 

## 4. Chosen professional role

**AI Digital Marketing Operations Manager** (manager-grade digital marketing operations manager, not a generic chatbot): SEO monitoring, technical SEO ops, organic search analysis, campaign monitoring, conversion analysis, CRM prioritization, follow-up coordination, task management, reporting, reminders, anomaly detection, recommendation/approval management. 

## 5. Target industry + users

**Digital marketing agencies + SMEs; ETB context; Ethiopian timezone; English.** Target users:

- `BUSINESS_OWNER`, `BUSINESS_ADMIN`, `MARKETING_MANAGER`, `SALES_MANAGER`, `SALES_AGENT`, `ANALYST`, `VIEWER`.
- **Agency owner/admin** with `FULL`, `READ_ONLY`, `MARKETING_ONLY`, approved client relationships.
- **SME owner/admin/manager**.
- Not global superadmin; no platform admin in organization role.
- **Approver**: authenticated actor with required permission; cannot approve own proposal if self-approval disabled (default disabled).

## 6. Personas

1. Agency marketing manager: multi-client, approvals, weekly reports, SEO/analytics/campaign tasks.
2. Client SME owner: daily ops, pending leads, follow-ups, alerts, reports.
3. Sales manager/agent: lead pipeline, follow-ups, qualified/won context.
4. Analyst/viewer: read-only dashboards/reports, no action execution.
5. Admin: config agent, notifications, automation, audit, security.

## 7. Business objectives

Faster evidence-based operations; fewer missed SEO/campaign/lead issues; safe task automation; reliable reports; reduced manual work; accurate metrics/provenance; traceability; safe failure. **Not** promise revenue/ranking increases; **not** automate ad spend; **not** replace humans for sensitive decisions.

## 8. Scope (Phase 1 design; Phase 2 P0/P1 implementation later)

**In:** agent chat, controlled tool registry, read-only SEO/GA4/GSC/campaign/conversion/CRM/report tools, SEO analysis, recommendation + action plan, task/follow-up creation after approval, report generation after permission, reminders after approval, Telegram approved notification after approval, scheduled monitoring, durable jobs, approvals, audit, frontend AI Operations, metrics accuracy, security.

**Out (not P0/P1):** no unrestricted SQL/shell; no autonomous paid campaign/ad-budget changes; no auto external customer messaging; no CMS publishing without explicit approval + existing permissions; no new CMS provider as part of agent; no Google Ads/Meta execution unless real provider later; no fake metrics; no deleting production data through agent; no sensitive payment operation; no separate microservices; no Kafka requirement; no replacing existing modules; no auto-merge/approval; no production enablement default. `AGENT_ENABLED=false`. Optional `scheduleFollowUp`, `scheduleOperationalReminder` etc are proposed exact names. 

## 9. Functional requirements

**FR-001** Authorized user can ask AI agent for analysis; organization context from authenticated session.  
**FR-002** Agent retrieves actual SEO audit data only from authenticated organization (`getSEOAudit`).  
**FR-003** Recommendations include verifiable source metrics, evidence, freshness, provenance, `OBSERVED_FACT` vs `CALCULATED_METRIC` vs `AI_INTERPRETATION`.  
**FR-004** Agent generates marketing task drafts; `createMarketingTask` only executes after permission + approval; no duplicate tasks idempotently.  
**FR-005** Sensitive actions require explicit human approval before backend execution.  
**FR-006** Backend determines tool availability from actual `Permission`, not Gemini.  
**FR-007** All tool inputs treated untrusted; schemas validated; outputs validated.  
**FR-008** Organization IDs from model ignored/rejected; backend resolves context; revalidates resource ownership + membership + permission.  
**FR-009** `getCampaignPerformance` returns `actualRevenue`, `estimatedPipelineValue`, `qualifiedLeads`, `verifiedPurchases`, `advertisingSpend`, `spendSource`, `providerSynchronized`, `dataFreshness`, `currency`, `timeRange`, `unknown`; no estimated-as-actual.  
**FR-010** `getSEOAudit` returns real `SeoAudit`, `SeoIssue`, `SeoCrawledPage`, status `PENDING/RUNNING/COMPLETED/FAILED`, scores; `NOT VERIFIED` if unavailable.  
**FR-011** `getOrganicSearchMetrics` returns GSC stored/live source, range, freshness, `NOT VERIFIED`/unknown; not zero for provider failure.  
**FR-012** `getPendingLeads` org-scoped CRM; `getPendingFollowUps` org-scoped tasks.  
**FR-013** `createMarketingTask`, `createFollowUpTask`, `scheduleFollowUp`, `scheduleOperationalReminder`, `sendApprovedTelegramNotification`, `createSEOImprovementPlan`, `generateClientReport` real backend operations, not placeholders.  
**FR-014** Proactive notifications only to verified recipient + org prefs; no sensitive data; no external message without explicit authorization.  
**FR-015** Scheduled monitoring persistent; `Daily SEO`, `Campaign`, `Lead`, `Weekly Client Report`, `Telegram Alert`.  
**FR-016** Every meaningful action recorded; verify external result before `EXECUTED_ACTION`.  
**FR-017** Recover safely; retry transient bounded; no duplicate side effects; failed notification not success.  
**FR-018** Frontend AI Operations workspace: Overview, Agent Chat, SEO Intelligence, Campaign Intelligence, Lead Follow-up Center, Recommendation Center, Approval Center, Automation Scheduler, Execution History, Notification Center; evidence, source, pending approval, execution, error; real API; no fake metrics.  
**FR-019** `Gemini` server-side only; `GeminiProviderAdapter`; configurable pinned model; bounded; structured; existing OpenAI-compatible + offline retained. No `GEMINI_API_KEY` in frontend.  
**FR-020** Approval payload immutable + hash; exact action; org; actor; expiry; single-use; cannot AI-approve; no payload mutation after approval.  
**FR-021** Agent conversations/history org-scoped; only authorized users.  
**FR-022** Reporting accurate + source + freshness + estimated vs verified.  
**FR-023** Notifications `sendApprovedTelegramNotification` only after approval + provider confirms; `429 retry_after`; no simulated success.  
**FR-024** Gemini requested operations only; no SQL; no shell; no unrestricted provider.  
**FR-025** Read-only tools no mutation; action tools separated.  
**FR-026** Frontend approval shows exact action before confirmation.  
**FR-027** Operational metrics + trace correlation + no secret logging.  
**FR-028** Existing OpenAI-compatible path preserved; not duplicate AI config.  
**FR-029** Offline deterministic fallback preserved; no fake tool execution.  
**FR-030** Current `CampaignChannel.TELEGRAM` is not Telegram sending; no claim.  
**FR-031** Optional Google Calendar only if real + approval + scope; not P0.  
**FR-032** No `PURCHASE`/`QUALIFIED_LEAD` trust from public browser; server-authoritative existing.  
**FR-033** Durable email requirement in `05` / `07` must be implemented before production agent notifications.  
**FR-034** Existing AI `AiRecommendationStatus` etc not silently changed in Phase 1.  

**Tool list (exact names; see `03`):** read-only `getWebsiteOverview`,`getSEOAudit`,`getOrganicSearchPerformance`,`getCampaignPerformance`,`getConversionSummary`,`getLeadPipeline`,`getPendingFollowUps`,`getMarketingReports`,`getRecentOperationalEvents`, + required `getOrganicSearchMetrics`,`getPendingLeads`; action `createMarketingTask`,`createFollowUpTask`,`generateClientReport`,`scheduleOperationalReminder`,`sendApprovedTelegramNotification`,`createSEOImprovementPlan`, + required `scheduleFollowUp`. Also support `getCampaignPerformance` etc not `getCampaignPerformance2`. 

## 10. Non-functional requirements

**NFR-001** every agent op authenticated user + active org + backend permission.  
**NFR-002** cross-tenant denied; no `organizationId` from model.  
**NFR-003** traceable `traceId`, `executionId`, `jobId`, `idempotencyKey`, actor/org/tool/args-hash/status/timestamps.  
**NFR-004** retry idempotent where applicable; external retries safe.  
**NFR-005** external provider failure no false success; `FAILED/RETRYING/PENDING` honest.  
**NFR-006** bounded retries/time/tokens/tool-calls/output; rate limits; no infinite loop.  
**NFR-007** persistent jobs; no lost scheduled work; leases; recovery.  
**NFR-008** secrets server-side; no token logging; no prompt leakage; retrieved content untrusted.  
**NFR-009** `PENDING,PROCESSING,COMPLETED,FAILED,RETRYING` exact job statuses; `PENDING...SENT...` email separate.  
**NFR-010** no fabricated metrics; unknown unavailable.  
**NFR-011** performance: bounded data; pagination; no N+1; no slow HTTP in DB tx.  
**NFR-012** accessibility; responsive; no fake UI.  
**NFR-013** observability + no PII logging.  
**NFR-014** production defaults safe; `AGENT_ENABLED=false`, approval true, no auto sensitive.  
**NFR-015** no secrets in source/NEXT_PUBLIC.  
**NFR-016** no production external action in Phase 1.  

## 11. User stories

- US-001 As manager, ask SEO analysis; actual audit + recommendations.  
- US-002 As manager, review evidence/source/freshness.  
- US-003 As manager, create follow-up task only after approval.  
- US-004 As manager, schedule recurring SEO monitoring; survives restart.  
- US-005 As manager, receive Telegram alert only approved + real provider.  
- US-006 As manager, inspect execution history + verify result.  
- US-007 As manager, see accurate ROAS/revenue/pipeline/spend separation.  
- US-008 As manager, reject/edit proposal before approval; edit invalidates approval.  
- US-009 As viewer, read allowed, not mutate.  
- US-010 As agency manager, only approved client org.  
- US-011 As admin, configure agent safe defaults.  
- US-012 As user, see provider failure + retry safe.  

## 12. Acceptance criteria

- Real data from reusable service, no hardcoded metrics.  
- Cross-tenant scenario `Organization A manager cannot retrieve Organization B metrics via AI tool`.  
- Tool invalid schema rejected; unknown tool rejected; `organizationId` from model cannot escalate.  
- AI cannot approve; expired/reused approval fails; payload modification invalidates.  
- Sensitive action not executed without explicit authorized approval.  
- Duplicate request no duplicate side effect.  
- Persistent job `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING`; lease + stale recovery + bounded retry + idempotency.  
- External provider failure not success; Telegram `429 retry_after`, SMTP no simulated prod.  
- `EXECUTED_ACTION` only after backend verification.  
- Recommendation not marked executed.  
- Real `Gemini` not claimed live without credentials; `NOT VERIFIED`.  
- `getCampaignPerformance` output categories correct.  
- Screenshots + a11y required in Phase 2 not claimed in Phase 1.  

## 13. User workflows

Agent request → authenticate → org resolve → permission → bounded read → deterministic metrics → Gemini structured reasoning → tool proposal validation → risk → approval → execute existing service → verify → persist → notify → audit. Scheduled workflows `Daily SEO`,`Campaign`,`Lead`,`Weekly Client Report`,`Telegram`. 

## 14. Business rules

Read-only tools no mutation. Action tools re-authorized. `PURCHASE`,`QUALIFIED_LEAD`, spend, CMS publishing, external messages server-authoritative. No ad budget automation. No hidden fallback success. No auto external message. Qualifying existing lead updates existing not duplicate. No duplicate conversion. Organization always safe. `REQUIRES_RECONCILIATION` billing not relevant to agent revenue. Agency `FULL/READ_ONLY/MARKETING_ONLY`, no escalation. `AiRecommendationStatus` separate. 

## 15. Data requirements

Reuse `users`,`organizations`,`organization_members`,`agency_client_relationships`,`websites`,`seo_audits`,`seo_issues`,`seo_crawled_pages`,`marketing_campaigns`,`crm_leads`,`crm_lead_activities`,`google_oauth_credentials`,`google_analytics_snapshots`,`google_search_console_snapshots`,`tracking_events`,`visitor_attribution`,`tracking_configurations`,`chatbot_*`,`ai_recommendations`,`audit_logs`,`payment_transactions`,`organization_subscriptions`,`cms_connections`,`cms_sync_logs`. Proposed only minimum tables in `05`. No raw secrets; no raw token in email/outbox; org context every row. 

## 16. Integration requirements

Gemini API official server; Telegram Bot API official; Google OAuth/GA4/GSC reuse; no Google Site Kit claim; no Calendar P0; no Google Ads/Meta P0; no Telegram currently; no notification currently. Live providers require credentials NOT VERIFIED. 

## 17. Security requirements

No unrestricted DB/shell; tool allowlist; schema; permissions; tenant; prompt injection; secret redaction; approval immutable; no AI self-approval; rate limit; audit; no public Gemini; no sensitive logs; no raw token; production config; no sensitive auto actions. 

## 18. Error handling

Explicit tool errors; provider timeouts; malformed; permission denied; not found hidden; invalid proposal; approval expired; conflict; job retry; permanent fail; no false success; honest UI. 

## 19. Monitoring requirements

trace; job metrics; provider errors; approval; notification; queue; usage/cost; no secrets; `SecurityControlMetrics`; logs; `X-Trace-Id`. 

## 20. Testing requirements

See `09-TEST-STRATEGY.md`. Includes security scenarios listed. 

## 21. Deployment requirements

No `AGENT_ENABLED` default true; `AGENT_APPROVAL_REQUIRED=true`; production fail safe; secrets; provider config; DB migrations; worker; no production external test without authorization; `NOT VERIFIED` honest. 

## 22. Risks and mitigations

Prompt injection; overbroad tools; wrong approval; duplicate side effects; provider outage; scheduler crash; ROAS mislabel; stale Google; incomplete Gemini; no Telegram; docs drift; existing email/SEO reliability; hardcoded offline text. Mitigations in `07`,`08`. 

## 23. Implementation priorities

P0 essential in `08`; P1 high value; P2 optional. No promises beyond deadline. 

## 24. Success metrics

Cross-tenant tests 100%; no unapproved sensitive action; no fabricated metric; no duplicate; restart recovery; provider honesty; UI usability; reduce manual time; report accuracy; coverage. Not claim revenue uplift.
