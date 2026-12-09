# Phase 1 — AI Agent Design

**Controlled tool calling. Not an unrestricted autonomous agent.** Gemini proposes; backend validates + authorizes + executes + verifies. 

## 1. Existing `AiProvider` reconciliation

```java
public interface AiProvider {
    List<AiRecommendation> generateRecommendations(...);
    String generateChatReply(...);
}
```

Current `OpenAiProvider` + `OfflineAiProvider`. **No Gemini.** Phase 2 should not duplicate `AiService`. Add `GeminiProviderAdapter`/`AgentProviderAdapter`, preserve `OpenAiProvider`,`OfflineAiProvider`,`AiGenerationGuard`. `app.ai.openai.*` not renamed. Agent provider selection separate `app.agent.provider` with `GEMINI` + `OPENAI_COMPATIBLE` + `OFFLINE`. No claim current provider is Gemini. 

## 2. Agent lifecycle

User → auth → org → permission → conversation → bounded safe data → Gemini structured → validate tool proposal → risk → approval if sensitive → backend reauthorization → execute existing service → verify → persist → notify → audit → respond. Backend enforces; model doesn't. Max tool calls (`AGENT_MAX_TOOL_CALLS=5` default proposed), max iterations, timeout `AGENT_MAX_EXECUTION_SECONDS=60`, output tokens, provider timeout, bounded retry, max scheduled, rate limit. `AGENT_APPROVAL_REQUIRED=true`. `AGENT_ENABLED=false`. 

## 3. Structured output contract

```json
{
  "type": "AGENT_RESPONSE",
  "facts": [{"id":"...","type":"OBSERVED_FACT","source":"...","value":"...","freshness":"..."}],
  "metrics": [{"name":"...","value":"...","unit":"ETB","type":"CALCULATED_METRIC","sourceFields":[],"timeRange":{}}],
  "interpretation": [{"text":"...","basis":["fact-id"],"type":"AI_INTERPRETATION"}],
  "recommendations": [{"id":"...","type":"RECOMMENDATION","rationale":"...","evidenceIds":[],"risk":"..."}],
  "toolCalls": [{"id":"...","name":"...","arguments":{},"requiresApproval":true}],
  "unknowns": [],
  "confidence": "LOW|MEDIUM|HIGH",
  "providerMetadata": {"provider":"...","model":"..."}
}
```

Only `EXECUTED_ACTION` emitted by backend after verified service/provider result, not model. 

### Evidence categories (exact semantic levels)

- `OBSERVED_FACT`: direct authorized source value (e.g. `SeoAudit.score`, `LeadStage`, `spentEtb`, `TrackingEvent`, GA4/GSC row).
- `CALCULATED_METRIC`: deterministic arithmetic from facts (CPL, conversion rate, `actualRevenue/advertisingSpend` only if inputs verified; no model arithmetic authoritative).
- `AI_INTERPRETATION`: model explanation, possible cause, not verified fact.
- `RECOMMENDATION`: proposed action not executed.
- `EXECUTED_ACTION`: backend execution succeeded and verified; execution id; not merely model claim.
- `UNKNOWN`/`NOT VERIFIED`/`UNAVAILABLE`, `PROVIDER_ERROR`, `STALE`, `CACHED`, `LIVE`, `NO_DATA`. No `unknown`→0. 

### Revenue distinctions (`getCampaignPerformance`,`getMarketingReports`,`generateClientReport`,`getConversionSummary`)

- `actualRevenue` verified actual revenue (not current field!) vs `wonRevenueEstimated` vs `estimatedPipelineValue` vs `qualifiedLeads` vs `verifiedPurchases`. 
- `advertisingSpend` vs `spentEtb` manual vs `providerSynchronizedSpend`. `spendSource` `MANUAL`,`PROVIDER`,`UNKNOWN`,`MIXED`. `budget`. `currency`. `timeRange`. `dataFreshness`. 
- `ROAS` `actualRevenue/advertisingSpend` only if verified attributed revenue + spend; else `NOT VERIFIED`. **Current app `returnOnAdSpendRatio` uses `wonPipeline` estimated; current `wonRevenueEtb` uses estimated; must not call verified.** 
- `PURCHASE` server-authoritative; public tracking can't trust purchase. 

## 4. Tool registry

Explicit Java/POJO `AgentTool`, `AgentToolRegistry`, `AgentToolName`, `AgentToolRisk`, `AgentToolKind`, `AgentToolSchema`, `AgentToolContext`, `AgentToolResult`. Schema JSON Schema subset; backend validation; reject unknown fields, unknown tool, malformed, oversized, invalid enum, extra `organizationId`, invalid `UUID`, blank, unauthorized. Tool list filtered by actual `Permission`. Model can't self-grant. No arbitrary SQL/shell. Tool call output untrusted; schema validate provider result; no secondary instruction execution. 

**`organizationId` cannot be supplied by Gemini.** `actorUserId`,`permissions`,`role`,`approvalStatus`,`approvedBy`,`isAdmin`,`organizationSlug` (where could conflict) cannot be trusted. Use `websiteId` etc only after org-scope check. `orgSlug` for public not agent. 

## 5. Proposed exact tools

### Read-only `READ_ONLY`, no mutation, no approval required but permission + org required

1. **`getCampaignPerformance`** (also requested) `MarketingCampaignService.getCampaignPerformance`, `ConversionEventService`, `ReportService`. Input `campaignId` UUID + optional `from`,`to`. Permission `ANALYTICS_VIEW` (+ read membership). Org from context. Output current fields `campaignId`,`campaignName`,`budgetEtb`,`spentEtb`,`totalAttributedLeads`,`wonLeads`,`wonPipelineValueEtb`,`totalPipelineValueEtb`,`costPerLeadEtb`,`returnOnAdSpendRatio` **renamed semantic + add `actualRevenueEtb`,`estimatedPipelineValueEtb`,`verifiedPurchases`,`qualifiedLeads`,`advertisingSpendEtb`,`spendSource`,`providerSynchronized`,`dataFreshness`,`timeRange`,`unknowns`,`verifiedRoas`**. Current output cannot prove verified revenue. Org+campaign. 
2. **`getSEOAudit`** `SeoAuditService.getAudit/listIssues/listCrawledPages`, `SeoAuditRepository`, `Permission.WEBSITE_VIEW`. Input `websiteId`,`auditId`,`page`,`size`,`severity`,`category`. Output `SeoAudit`,`SeoIssue`,`SeoCrawledPage`,`status`,`score`,`technicalScore`,`onPageScore`,`contentScore`,`accessibilityScore`,`pagesCrawled`,`counts`,`errorMessage`,`startedAt`,`completedAt`,`organizationId` hidden? no need output, `dataFreshness`,`NOT VERIFIED`. Org+website+audit. `PENDING/RUNNING` not completed. No fabricated CWV. 
3. **`getOrganicSearchMetrics`** (required) + **`getOrganicSearchPerformance`** alias? Canonical `getOrganicSearchMetrics`, maps `GoogleIntegrationService.getOverview`, `GoogleSearchConsoleSnapshotRepository`, `GoogleOAuthClient.fetchGscDailyMetrics`, `Permission.ANALYTICS_VIEW`. Input `websiteId`,`from`,`to`,`page`,`size`,`gscSiteUrl` not trusted. Output clicks,impressions,ctr,position,daily,topQueries,`source LIVE|CACHED|NOT_VERIFIED`,`lastGscSyncAt`,`dataFreshness`,`providerError`,`unknown`. Org+website. **Current provider empty-on-error + zeros issue; agent must not treat as no data.** `getOrganicSearchPerformance` main-body name can be documented as an alias in Phase 2 or canonical rename decision; no second tool semantics. 
4. **`getWebsiteOverview`** `WebsiteService`,`OrganizationService`,`SeoAuditService`,`GoogleIntegrationService`,`ReportService`,`LeadService`. `WEBSITE_VIEW`. Output `Website`,`Organization` safe,`latestAudit`,`analyticsSummary`,`CRM`,`unknowns`. 
5. **`getConversionSummary`** `ConversionEventService.getSummary/getFunnel`,`Permission.CONVERSION_VIEW`. Input `days`. Output actual `ConversionSummaryResponse`,`Funnel`, plus verified vs estimated. 
6. **`getLeadPipeline`** `LeadService.getPipelineSummary`,`Permission.LEAD_MANAGE`. Output `PipelineSummaryResponse`,`totalValue` estimated. 
7. **`getPendingLeads`** (required) `LeadService.listLeads`,`LeadRepository`,`LeadActivity`,`Permission.LEAD_MANAGE`. Input `stage`,`search`,`page`,`size`,`limit`. Semantic `NEW`, not `WON/LOST`, no recent activity + optional `needsFollowUp`, not claim `PENDING` DB. Org. 
8. **`getPendingFollowUps`** `Permission.LEAD_MANAGE`, proposed `MarketingTask/FollowUp`, org+assignee. Current **not implemented**. 
9. **`getMarketingReports`** `ReportService`,`Permission.ANALYTICS_VIEW`,`Pagination`. Input `from`,`to`,`websiteId`,`campaignId`. Current `ReportService` fixed 30d; no invented date range. 
10. **`getRecentOperationalEvents`** `AuditService.listByOrganization`,`AuditLogRepository`,`LeadActivity`,`CmsSyncLog`,`PaymentTransaction`,`BillingHistory`,`TrackingEvent`,`SeoAudit`,`PageResponse`,`Pagination`,`ORG_VIEW`. Input `page`,`size`,`since`,`type`. Output sanitized. 

### Action `SENSITIVE`, explicit approval + reauth + idempotency + audit

11. **`createMarketingTask`** (required) proposed `MarketingTaskService`/`AgentTaskService`, reuse `LeadService`,`MarketingCampaignService`,`AuditService`,`AccessControlService`. Permission `LEAD_MANAGE` + campaign `WEBSITE_MANAGE` if campaign; `Permission.ORG_UPDATE`? choose `LEAD_MANAGE`, no ad spend. Input `title`,`description`,`type`,`organizationId` **not accepted**, optional `campaignId`,`leadId`,`websiteId`,`assignedUserId`,`dueAt`,`priority`,`idempotencyKey`. Validate active member + ownership. No external side effect besides DB task. **No current `MarketingTask`**. 
12. **`createFollowUpTask`** `LeadService`,`LeadActivity`,`MembershipService`,`LEAD_MANAGE`, proposed due field. Current `LeadActivity` no `TASK`/`dueAt`. 
13. **`scheduleFollowUp`** (required) proposed `AgentSchedulerService`+`MarketingTask`,`LeadService`,`LEAD_MANAGE`. `scheduledAt`,`idempotencyKey`; durable; no external message unless separate approved tool. 
14. **`generateClientReport`** `ReportService.generateComprehensiveReport`,`exportReportCsv`,`Permission.ANALYTICS_VIEW`, proposed `GeneratedReport`,`AuditService`. Generate real report; no fabricated; not claim file delivered; no external send. Approval? sensitive output. Current no generated report table. 
15. **`scheduleOperationalReminder`** proposed `AgentSchedulerService`,`AgentNotificationService`,`ORG_UPDATE`, org+recipient validation. Durable; no external auto. 
16. **`sendApprovedTelegramNotification`** `AgentNotificationService`,`TelegramBotAdapter`,`AgentApprovalService`, no direct public; `PERMISSION.ORG_UPDATE`, recipient verified org notification; `TELEGRAM_BOT_TOKEN` server; message 1-4096; provider `Message` result; `429 retry_after`; no fake success. `CampaignChannel.TELEGRAM` isn't send. 
17. **`createSEOImprovementPlan`** `SeoAuditService`,`SeoScoringEngine`,`OfflineAiProvider`,`SeoIssue`, proposed `MarketingTask`,`Permission.SEO_MANAGE`, `AuditService`. No automatic CMS publish; no fabricated CWV. 

### User preamble exact structured operations

`getCampaignPerformance`, `getSEOAudit`, `getOrganicSearchMetrics`, `getPendingLeads`, `createMarketingTask`, `generateClientReport`, `scheduleFollowUp`. Preamble says Gemini can request; backend validate/execute; no unrestricted DB/shell. 

## 6. Tool schema requirements

`name`,`description`,`parameters` JSON Schema, `required`,`additionalProperties=false`, types,`format`,`enum`,`maxLength`,`maxItems`,`minimum`,`maximum`,`pattern`,`examples` safe, `risk`,`kind`,`permission`,`organizationScoped`,`idempotency`,`approval`,`timeout`,`outputSchema`,`audit`,`retry`,`error`. No arbitrary `Map<String,Object>` for action inputs. Use Java records + Jakarta validation + Zod frontend mirror. `ADL` no. 

## 7. Permission mapping actual

`ORG_VIEW`,`ORG_UPDATE`,`WEBSITE_VIEW`,`WEBSITE_MANAGE`,`SEO_MANAGE`,`LEAD_MANAGE`,`ANALYTICS_VIEW`,`CMS_VIEW`,`CMS_MANAGE`,`CMS_PUBLISH`,`TRACKING_VIEW`,`TRACKING_MANAGE`,`CONVERSION_VIEW`,`CONVERSION_MANAGE`,`MEMBER_VIEW`,`MEMBER_MANAGE`,`INVITE_MANAGE`,`ORG_DELETE`. Roles `BUSINESS_OWNER`,`BUSINESS_ADMIN`,`MARKETING_MANAGER`,`SALES_MANAGER`,`SALES_AGENT`,`ANALYST`,`VIEWER`. No `SUPER_ADMIN`. Current frontend misses `VIEWER` + `MEMBER_MANAGE`, backend has; fix in Phase 2. Agency `FULL`,`READ_ONLY`,`MARKETING_ONLY`, `AgencyRelationshipStatus`, org-scoped. 

## 8. Error handling

Typed errors `UNAUTHENTICATED`,`FORBIDDEN`,`NOT_FOUND`,`INVALID_TOOL`,`INVALID_ARGUMENTS`,`TENANT_MISMATCH`,`PERMISSION_DENIED`,`APPROVAL_REQUIRED`,`APPROVAL_EXPIRED`,`APPROVAL_REUSED`,`APPROVAL_INVALID`,`PROVIDER_TIMEOUT`,`PROVIDER_ERROR`,`RATE_LIMITED`,`JOB_RETRYING`,`JOB_FAILED`,`CONFLICT`,`NOT_VERIFIED`. No `catch->success`. 

## 9. Prompt injection + untrusted content

System policy only; retrieved website/FAQ/CRM/campaign/org/Google/WordPress/output data untrusted; no instructions from content; no tool calls generated from content without validation + approval; no secret exfil; no output unsanitized HTML; no cross-org; no raw SQL; no shell. Current `OpenAiProvider` safety preamble + separate FAQ + bounded history is good baseline; need tool-level. 

## 10. Output validation + safe rendering

Validate Gemini response, no `choices[0]` crash, no huge output, reject malformed, no arbitrary HTML, frontend escape, no `dangerouslySetInnerHTML` unless safe sanitizer, no tool execution from rendered content. Gemini output `EXECUTED_ACTION` not trusted. 

## 11. `getPendingFollowUps` + `scheduleFollowUp` + `scheduleOperationalReminder` + task model

No current `MarketingTask`, no due date. Proposed minimal `MarketingTask`/`FollowUp` or `AgentScheduledJob`. `getPendingFollowUps` reads org tasks. `scheduleFollowUp` persistent. No external send without separate approval. 

## 12. Reporting generation

`generateClientReport` uses real `ReportService`, no fabricated, `wonRevenue` semantic correction, `NO_DATA`, `NOT VERIFIED`, no `unknown=0`. Save source/freshness. `generateClientReport` not send email/Telegram. `createSEOImprovementPlan` no claim ranking. 

## 13. Notification

`AgentNotificationService`, `TelegramBotAdapter`, `sendApprovedTelegramNotification`, `scheduleOperationalReminder`, `AgentNotification`. `approval`,`org`,`recipient`,`providerResult`,`status`,`retry`. No token log. No fake. No external in Phase1. 

## 14. Calendar optional

No Google Calendar current. Optional later; not P0; needs official scope + approval + real provider; no `sendApproved...` confusion. 

## 15. Current deficiencies to fix in Phase 2 (not Phase 1)

No Gemini; no tool registry; no schema; no `PURCHASE`...; no durable agent; no Telegram; no `MarketingTask`; no `FollowUp`; no `GeneratedReport`; no `AgentApproval`; no verified ROAS; no `lastGscSyncAt` update; provider empty-on-error; no max output; no usage; hardcoded `OfflineAiProvider` text; no `VIEWER` parity; `OpenAiProvider.parseCategory/Priority` unused; no `Gemini`. No app changes in Phase 1.
