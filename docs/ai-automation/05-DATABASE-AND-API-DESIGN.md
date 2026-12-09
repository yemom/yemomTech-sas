# Phase 1 — Database and API Design

**No migration created. No schema change. No application code.** Design minimum persistence. Current Flyway V1–V23. Next `V24__agent_*` **proposed only**; must inspect `schema history`, `constraints`, existing data before Phase 2; no editing applied. `ddl-auto=validate`, `open-in-view=false`. 

## 1. Reuse before adding

**Reuse** `organizations`,`organization_members`,`users`,`websites`,`seo_audits`,`seo_issues`,`seo_crawled_pages`,`marketing_campaigns`,`crm_leads`,`crm_lead_activities`,`google_oauth_credentials`,`google_analytics_snapshots`,`google_search_console_snapshots`,`tracking_events`,`visitor_attribution`,`tracking_configurations`,`ai_recommendations`,`chatbot_conversations`,`chatbot_messages`,`chatbot_configs`,`audit_logs`,`organization_invitations`,`payment_transactions`,`organization_subscriptions`,`cms_connections`,`cms_sync_logs`. No duplicate `AiRecommendation`. `LeadActivity` can record basic notes but no scheduled `TASK`. No current `MarketingTask`. No `Notification`. No `Agent*`. 

## 2. Generic durable job requirement mapping

The assignment requires persistent jobs with `PENDING`,`PROCESSING`,`COMPLETED`,`FAILED`,`RETRYING`, idempotency, leases, bounded retries, crash recovery. Current `SeoAuditStatus` `PENDING/RUNNING/COMPLETED/FAILED`, no lease; current email no `PENDING/PROCESSING/SENT/FAILED`, no retry; current billing `PaymentStatus` separate `REQUIRES_RECONCILIATION`, `@Scheduled` no lease. **Use one `agent_jobs` + `agent_execution_attempts`; do not add unrelated scheduler. Consider separately repairing `seo` + `email` durable jobs using same pattern; not P0 for agent if agent uses its own durable jobs.** No Kafka. 

**Naming note:** assignment suggests `AgentScheduledJob`,`AgentExecutionAttempt`. We propose `agent_jobs`+`agent_execution_attempts`, but can name `agent_scheduled_jobs`. Exact names not mandatory. 

## 3. Proposed entities (not created)

### `AgentConversation`
`id UUID PK`, `organizationId`, `actorUserId`, `title`, `status`, `createdAt`,`updatedAt`, `lastMessageAt`, `metadata safe`. Org + actor + conversation id checks. No secret. `AgentMessage` separate.

### `AgentMessage`
`id`, `conversationId`, `organizationId`, `role USER|ASSISTANT|SYSTEM|TOOL`, `content`, `safeMetadata`, `createdAt`. Retention. Not expose other org. No token. 

### `AgentExecution`
`id`, `organizationId`, `actorUserId`, `conversationId`, `requestId`, `traceId`, `idempotencyKey UNIQUE`, `status PENDING|PROCESSING|COMPLETED|FAILED|RETRYING`, `toolName`, `inputHash`, sanitized input, `output sanitized`, `startedAt`,`completedAt`,`error`, `approvalId`, `jobId`. **Execution vs proposal.** No raw secret. 

### `AgentActionProposal`
`id`, `organizationId`, `actorUserId`, `conversationId`, `executionId`, `toolName`, `payload canonical JSON`, `payloadHash SHA-256`, `risk`, `status PROPOSED|PENDING_APPROVAL|APPROVED|REJECTED|EXPIRED|CANCELLED|EXECUTING|COMPLETED|FAILED`, `expiresAt`, `createdAt`,`updatedAt`, `idempotencyKey`, `evidence`. `organizationId` server; no `approvedBy` model. 

### `AgentApproval`
`id`, `proposalId`, `organizationId`, `approvedByUserId`, `approvalType`, `payloadHash`, `status`, `approvedAt`, `expiresAt`, `consumedAt`, `rejectedAt`, `createdAt`. single-use; no AI; actor reauth; no payload change; exact action; no `approvedBy=model`. 

### `agent_jobs` / `AgentScheduledJob`
`id`, `organizationId`, `actorUserId`, `jobType`, `status PENDING|PROCESSING|COMPLETED|FAILED|RETRYING`, `payload`, `idempotencyKey UNIQUE`, `scheduledAt`,`nextRunAt`, `leaseOwner`,`leaseExpiresAt`, `attempts`,`maxAttempts`,`lastError`, `createdAt`,`updatedAt`,`completedAt`, `organization_id`. `UNIQUE(organization_id, idempotency_key)`. **Atomic claim** `FOR UPDATE SKIP LOCKED`; lease expiry; stale recovery; backoff jitter; no work lost. Revalidate membership/permission at execution. `@Scheduled` triggers. 

### `AgentExecutionAttempt`
`id`, `jobId/executionId`, `attemptNumber`, `status`, `startedAt`,`completedAt`,`error`, `provider`, `providerRequestId`, `retryAfter`, `traceId`. 

### `agent_notifications` / `AgentNotification`
`id`, `organizationId`, `recipientUserId`, `channel TELEGRAM`, `payload`, `status PENDING|PROCESSING|SENT|FAILED|RETRYING`, `approvalId`, `providerMessageId`, `retryCount`, `nextRetryAt`, `createdAt`,`sentAt`, no token. Could reuse `agent_jobs`. No claim current. 

### `MarketingTask` / `FollowUp` proposed (no current)
`id`, `organizationId`, `leadId`,`campaignId`,`websiteId`, `assignedUserId`, `title`,`description`,`type`,`status`,`priority`, `dueAt`,`scheduledAt`, `completedAt`, `createdBy`,`createdAt`,`updatedAt`, `idempotencyKey`. `LEAD_MANAGE`; active member; org. If no separate table, `LeadActivity` + `agent_jobs` minimal, but pending follow-up query requires due semantics. **Not create if reuse approved; no duplicate CRM.** 

### `GeneratedReport` proposed (no current)
`id`, `organizationId`, `actorUserId`, `type`, `range`, `status`, `sourceSnapshot`, `output`, `provenance`, `createdAt`, no external send. `ANALYTICS_VIEW`. 

## 4. Constraints / indexes

`NOT NULL organizationId`, FK org, `ON DELETE CASCADE` carefully, `UNIQUE(organization_id, idempotency_key)`, `UNIQUE(organization_id,event...)` existing, proposal hash, approval single-use, no secret, `status CHECK`, `org` index, `nextRunAt`,`leaseExpiresAt`,`createdAt`, `@Version`, `@Lock`. No fake. 

## 5. Existing `AuditLog`

`AuditLog`, `AuditAction`, `AuditService`, `audit_logs`, secret scrub, `AuditLogController`. `organizationId`,`actorUserId`,`action`,`targetType`,`targetId`,`metadata JSONB`,`traceId` currently not separate. Proposed `AgentAuditService` + existing `AuditService`, no duplicate audit. No `AuditAction.AGENT_*` yet. No weakening fire-safe existing; agent must not silently lose. 

## 6. Proposed API conventions (must match existing)

Base `/api/v1`. `PageResponse`,`Pagination`,`Pagination.of`, `Pageable`,`@Valid`,`CurrentUser`,`AccessControlService`, `GlobalExceptionHandler`, `ErrorResponse`, `X-Trace-Id`. Proposed routes `/api/v1/organizations/{organizationId}/agent/...`, not `/api/v1/agent` with model org. `organizationId` path still verified. No unrestricted. 

### Proposed `AgentController`
- `POST /api/v1/organizations/{organizationId}/agent/conversations`
- `GET .../conversations`
- `GET .../conversations/{conversationId}`
- `POST .../conversations/{conversationId}/messages`
- `GET .../executions` + `GET .../executions/{executionId}` + `GET .../executions/{executionId}/attempts`
- `GET .../recommendations` (reuse AI)
- `POST .../recommendations/{recommendationId}/approval...`? prefer agent proposals.
- `GET .../proposals` + `GET .../proposals/{proposalId}` + `POST .../proposals/{proposalId}/approve` + `POST .../proposals/{proposalId}/reject` + `POST .../proposals/{proposalId}/cancel`
- `GET .../approvals`
- `GET .../automations` + `POST .../automations` + `PATCH .../automations/{id}` + `POST .../automations/{id}/pause` + `POST .../automations/{id}/resume` + `DELETE .../automations/{id}`
- `GET .../notifications` + `PATCH .../notifications/{id}` prefs + `GET .../notifications` + no send raw.
- `GET .../audit`. 

### Existing-style naming in prompt
`/api/v1/agent/conversations`,`messages`,`executions`,`recommendations`,`approvals`,`automations`,`notifications` listed as candidates. But **organization context must be server resolved**; prefer `/api/v1/organizations/{organizationId}/agent`. Prompt says adapt. 

### Request/response examples (no fake current)
`CreateConversation {title}`, `SendAgentMessage {message,conversationId?,idempotencyKey}` → `AgentResponse {facts,metrics,interpretation,recommendations,pendingApprovals,executionId,unknowns}`. `ApproveProposal {proposalId}` **no payload** to prevent mutation; `Reject`. `CreateSchedule {type,schedule,payload,idempotencyKey}`; `Telegram` no arbitrary chat unless verified. `PageResponse`. Errors `400,401,403,404,409,429,500,503`. No secrets. 

## 7. Transaction boundaries + provider

No external provider inside DB tx; short tx; revalidate; `@Version`; `@Lock`; `@Transactional`; `afterCommit`; idempotent. Gemini output validation before action. Approval separate request. Scheduled reauth. 

## 8. Data retention + security

No secrets; redact; no raw `organization B`; no raw tokens in logs; `AgentMessage` retention; `safeMetadata`. No cross-org. `organization_id`. 

## 9. ROAS + revenue schema need

No `actualRevenueEtb` currently. `lead.estimatedValueEtb`, `marketing_campaigns.spent_etb`, `tracking_events.value_etb`, no provider spend table, no verified purchase table. Proposed `actualRevenueEtb`, `revenueSource`, `revenueVerified`, `adSpendSource`, `providerSynchronizedSpend`, no claim. `CampaignPerformanceResponse` field `wonPipelineValueEtb`,`returnOnAdSpendRatio`,`wonRevenueEtb` can't be used as actual. No invented migration in Phase1. 
