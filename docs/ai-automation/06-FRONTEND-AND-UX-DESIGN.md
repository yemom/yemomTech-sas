# Phase 1 — Frontend and UX Design

**No frontend code. No new routes. No fake data. No screenshots yet.** Reuse `ApplicationLayout`,`AppSidebar`,`MobileSidebarDrawer`,`ApplicationHeader`,`BreadcrumbNavigation`,`nav-config`,`ui`,`RequireAuth`,`useAuth`,`currentOrg`,`can`, React Query, Zod. `app/workspace/layout`. No second shell. Backend authoritative. 

## 1. Proposed AI Operations workspace

Add Phase 2 `/workspace/ai-operations` (or `/workspace/agent`; no invented current route) under existing `app/workspace`. Add `AI Operations` nav group to `NAVIGATION_SECTIONS` only for roles with `ORG_VIEW` + relevant. Existing `/workspace/ai` retained. 

## Required views (10)

1. **AI Overview** `/workspace/ai-operations`: real KPIs, provider status, jobs, pending approvals, recent events, freshness, no fake.
2. **Agent Chat** `/workspace/ai-operations/chat`: conversation; show user request, AI response, evidence, source, `OBSERVED_FACT/CALCULATED_METRIC/AI_INTERPRETATION/RECOMMENDATION/EXECUTED_ACTION`, pending approvals, execution status, error. Real API.
3. **SEO Intelligence** `/workspace/ai-operations/seo`: `getSEOAudit`,`getOrganicSearchMetrics`,`createSEOImprovementPlan`, real `SeoAudit`, no CWV claims. 
4. **Campaign Intelligence** `/workspace/ai-operations/campaigns`: `getCampaignPerformance`,`getConversionSummary`, actual vs estimated, spend source, ROAS honest. 
5. **Lead Follow-up Center** `/workspace/ai-operations/follow-ups`: `getPendingLeads`,`getPendingFollowUps`,`createFollowUpTask`,`scheduleFollowUp`. 
6. **Recommendation Center** `/workspace/ai-operations/recommendations`: existing `AiRecommendation` + agent recommendations, evidence, risk, status, no auto. 
7. **Approval Center** `/workspace/ai-operations/approvals`: exact action, evidence, actor/org, expiry, approve/reject; no payload edit after approval; no self if disabled. 
8. **Automation Scheduler** `/workspace/ai-operations/automations`: scheduled jobs, next/last run, status `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING`, pause/resume, no fake. 
9. **Execution History** `/workspace/ai-operations/executions`: execution + attempts + tool + sanitized args + verified result + error; `X-Trace-Id`. 
10. **Notification Center** `/workspace/ai-operations/notifications`: `Telegram`, `SENT/PENDING/FAILED`, no fake, no token, no sensitive; preferences. 

## 2. Navigation

`ApplicationLayout`, role filter `filterNavigationForRole`, `can`. Add `AI Operations` group, no second global navbar. Existing `AI Insights & Bot`. `VIEWER` read-only. `Approval` action only allowed roles. `role-based visibility not security`. 

## 3. Conversation interface

`AgentMessage`, `AgentResponse`, source refs, no unsanitized HTML; loading; error; empty; pending; executed; no fake. 

## 4. Evidence + accuracy

Show `source`,`freshness`,`provider`,`live/cached`,`NOT VERIFIED`,`unknown`,`not connected`. Do not render `unknown=0`. `OBSERVED_FACT` vs `CALCULATED_METRIC` vs `AI_INTERPRETATION` vs `RECOMMENDATION` vs `EXECUTED_ACTION`. ROAS not verified. No advertising spend invented. 

## 5. Approval UX

Sensitive operations explicit confirmation. `ApprovalDialog`; exact tool + args + org + risk + evidence + expiry; cannot edit payload; separate approve request; no model auto. `can`. 

## 6. Scheduled automation UX

Only durable jobs; no `setInterval` as reliability; no fake `PASS`. `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING`. `AGENT_ENABLED`. 

## 7. Notifications

`Telegram`, no token in frontend, `SENT` only provider confirmed; no fake. `approval`. 

## 8. Responsive + accessibility

1920×1080,1440×900,1024×768,768×1024,390×844,360×800. `ApplicationLayout`, sidebar mobile drawer, keyboard, focus, Escape, ARIA, contrast, labels, no overflow, tables responsive, loading/empty/error. **Screenshots + axe Phase 2 NOT VERIFIED Phase1.** 

## 9. Real backend

React Query; no hardcoded; `PageResponse`; `Pagination`; `ErrorCallout`,`PageLoader`,`EmptyState`,`Badge`,`Button`,`Card`,`Input`,`Select`,`Spinner`,`PageLoader`. No new deps. No `setTimeout` success. `retry` backend. 

## 10. Role/org

`RequireAuth`, `currentOrg`, org switch reset/cache namespace, no stale `organizationId`, `Agency`; `PERMISSION`. No cross-org. 

## 11. Current `workspace/ai` 

Keep existing recommendations/chatbot. No claim `Gemini`. `usePublicChat` public chatbot separate. New agent hooks proposed. 

## 12. Not implemented Phase1
