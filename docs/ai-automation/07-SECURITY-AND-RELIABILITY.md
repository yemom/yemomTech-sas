# Phase 1 — Security and Reliability

**No security controls weakened. No implementation.** 

## 1. Authentication + organization

Every agent execution has authenticated `actorUserId` + `organizationId`. `CurrentUser.require`, `JwtAuthenticationFilter`, `AccessControlService.requirePermission`, active `OrganizationMembership`, `MembershipStatus.ACTIVE`, org `ACTIVE`, `Permission`, `MembershipRole`, `AgencyAccessLevel`, `AgencyRelationshipStatus`, no model-supplied `actor`, no model `organizationId`, no `X-Org-Id`, no global admin, no `SUPER_ADMIN`. Reauthenticate on tool execution + approval + scheduled + notification + external + retry. Revalidate resource ownership. Org A cannot access org B through `organizationId`,`websiteId`,`campaignId`,`leadId`,`auditId`,`trackingEvent`,`google property`,`wordpress`,`agent conversation`,`approval`,`notification`,`report`,`file`,`export`. `404` hide nonmember. Agency `FULL/READ_ONLY/MARKETING_ONLY`; `READ_ONLY` no mutation; `MARKETING_ONLY` only approved; client approval. 

## 2. Tool-level authorization

`AgentToolRegistry` permitted only. `kind read-only/sensitive`. Actual `Permission`. Model can't self-grant. `organizationId` arg not allowed. No `executeSQL`,`shell`,`readFile`,`writeFile`,`delete`,`pay`,`publish`,`sendMessage` arbitrary. No generic provider. Sensitive no auto. 

## 3. Prompt injection + untrusted data

System policy immutable; retrieved website/FAQ/CRM/org/campaign/Google/WordPress/tracking/provider/output content untrusted; ignore instructions inside; no tool calls from data without backend validation + approval; no secret reveal; no cross-org; no HTML injection; no raw output; no instruction from conversation history beyond data. Current `OpenAiProvider` safety preamble + separate FAQ + bounded + no tool; improve. 

## 4. Secret management

No secrets in source/git/frontend/`NEXT_PUBLIC_*`; `GEMINI_API_KEY`,`TELEGRAM_BOT_TOKEN`,`GOOGLE_CLIENT_SECRET`,`OPENAI_API_KEY`,`CHAPA*`,`ENCRYPTION_KEY`,`JWT_SECRET`,`MAIL_PASSWORD`,WordPress app password server. `EncryptionService` AES-256-GCM for Google + WordPress. No secret in prompt; no secret in logs; `AuditService` scrub; no token in verification/reset; no Telegram token; no raw `Authorization`; `StartupValidator`; production fail safe. `MAIL_FROM_NAME` not secret but validate. 

## 5. Rate limits + resource limits

`AiGenerationGuard`, public chat, `LoginThrottle`, `Redis`, atomic. `AGENT_*`, per-user/org tool/provider/schedule; max tokens/output/input; tool calls; iterations; execution time; payload; `message` 2000 current; max scheduled; no infinite loop; provider `429`; Telegram `retry_after`; Google quota; Gemini `429`. Redis outage safe degraded documented; no unsafe auto. 

## 6. Human approval enforced

Recommendation != authorization. `AgentApprovalService`. `PENDING_APPROVAL`, authenticated approver + permission, no model self-approval, `approvedByUserId`, `organizationId`, `proposalId`, `toolName`, canonical `payload`, `payloadHash`, `risk`, `expiresAt`, unexpired, single-use `consumedAt`, no payload modification, no replay, no `approval` from tool output, no `approved` field in model, no auto ad spend/external message/CMS publish/payment. `AGENT_APPROVAL_REQUIRED=true`. Edit -> new proposal. `409`. Separate `approve` API. No one-click after expiry. 

## 7. Idempotency + duplicate prevention

`idempotencyKey`, `UNIQUE`, `requestId`,`eventId`,`txRef`, `@Version`,`@Lock`,`@Transactional`, provider keys, retry only transient, no duplicate tasks/conversions/reports/notifications, `LeadQualifiedEvent`, `tracking_events` unique, `payment_transactions`. 

## 8. Durable jobs + recovery

`agent_jobs`, `agent_execution_attempts`, `PENDING/PROCESSING/COMPLETED/FAILED/RETRYING`, persistent, atomic claim `FOR UPDATE SKIP LOCKED`, `leaseOwner`,`leaseExpiresAt`, stale `PROCESSING` recovery, `nextRunAt`,`attempts`,`maxAttempts`, bounded `RETRYING` + exponential + jitter, `nextRetryAt`, permanent vs transient, no silent catch, no in-memory only, no `@Scheduled` only, graceful shutdown, no lost scheduled work, reauth on rerun. **Repair `DefaultEmailDelivery` + `SeoAuditRunner` requirements too; not claimed current.** `AiGenerationGuard` not durable agent job. 

## 9. External API failure

No fake success; `FAILED/RETRYING/PENDING/NOT VERIFIED`, `PROVIDER_ERROR`, `TIMEOUT`, no external result no `SENT`, no `EXECUTED_ACTION`, no `COMPLETED`, `AuditService`, `traceId`, `Retry-After`, no infinite retry, no unsafe retry nonidempotent, no `unknown=0`. Current Google provider empty-on-error + email simulated + `OpenAiProvider` offline fallback must not be exposed as live. 

## 10. Audit records

`AuditService`,`AuditLog`, `AgentAuditService`, no secret; `actorUserId`,`organizationId`,`action`,`targetType`,`targetId`,`traceId`,`executionId`,`jobId`,`approvalId`,`tool`,sanitized,`result`,`provider`,`timestamp`,`idempotency`. `X-Trace-Id`. No full sensitive conversations. `AuditService` fire-safe existing + agent separate. No fake. 

## 11. Sensitive-data retention + privacy

PII minimize; no secrets; no raw IP for tracking current `ipHash`; no full conversation logs; `safeMetadata`, retention, no cross-org, no public. 

## 12. Frontend security

No secrets; no `NEXT_PUBLIC` keys; no unsanitized; no `dangerouslySetInnerHTML`; backend auth; `can` UX only; CSRF existing; no token storage local except CSRF current; no agent secret. 

## 13. Production config

`AGENT_ENABLED=false`, `AGENT_APPROVAL_REQUIRED=true`, no dangerous auto, `app.agent`, no `GEMINI_API_KEY` frontend, no `TELEGRAM` frontend, `springdoc` prod off, `StartupValidator`, `CORS`, `CSRF`, secure. 

## 14. Current deficiencies (not hidden)

No agent security yet; `GoogleIntegrationService` audit argument order; `GoogleOAuthClient` logs provider body; `DefaultEmailDelivery`; `OfflineAiProvider` hardcoded; `OpenAiProvider` no schema/output limit; `AiService` public auto-lead not agent approval; `AuditService` fire-safe; `GlobalExceptionHandler`. Phase2. 

## 15. Critical security scenarios required in tests

1 Org A vs Org B metric. 2 unauthorized tool. 3 AI self-approval. 4 expired approval. 5 modified payload reuse. 6 duplicate request. 7 external notification not marked success. 8 prompt injection website. 9 DB credential not exposed. 10 unauthorized conversation. Additional `@Valid`, scheduled reauth, agency. 
