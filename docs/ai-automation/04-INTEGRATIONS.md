# Phase 1 — Third-Party Integration Plan

**No live credentials verified. No API calls to send in Phase 1. No claims of live verification.** Official docs checked on **2026-12-05** via `websearch`/`webfetch` where accessible. **Free-tier numbers are not guaranteed and must be rechecked in Phase 2.** Current repo integration state from code, not docs. 

## 1. Integration status legend

`EXISTING`, `EXISTING_NOT_LIVE_VERIFIED`, `PROPOSED`, `OPTIONAL`, `NOT IMPLEMENTED`, `NOT VERIFIED`, `PASS/FAIL/PARTIAL/SKIPPED` in Phase 2. Mocked tests not live. 

## 2. Primary integration 1 — Gemini API

**Status `PROPOSED`; current `NOT IMPLEMENTED`.** `git grep Gemini` no source. Current `OpenAiProvider` + `OfflineAiProvider`, `OPENAI_API_KEY`,`OPENAI_MODEL`,`OPENAI_BASE_URL`, no `GEMINI_API_KEY`. 

**Purpose:** natural language, interpretation, structured action planning, controlled tool selection. Backend executes; Gemini no DB/shell. 

**Official Gemini docs observed:** https://ai.google.dev/gemini-api/docs ; https://ai.google.dev/gemini-api/docs/get-started ; https://ai.google.dev/gemini-api/docs/function-calling ; https://ai.google.dev/gemini-api/docs/rate-limits ; https://ai.google.dev/gemini-api/docs/pricing . Gemini API key created in Google AI Studio; key env `GEMINI_API_KEY`; **no key in frontend**; server HTTPS. Function calling: model returns function calls; **application executes**; result sent back; schema supported subset; `function` tools; `tool_choice` `auto/any/none/validated`; no unrestricted; **model doesn't execute**. `429 RESOURCE_EXHAUSTED`. 

**Proposed config (Phase 2):** `GEMINI_API_KEY`, `GEMINI_MODEL` pinned no `latest`, `app.agent.gemini.*`, provider `app.agent.provider=GEMINI`, timeout, retry, output max, rate limit, structured schema, `AGENT_*`. No `NEXT_PUBLIC_GEMINI*`. 

**Quotas:** RPM/TPM/RPD, per project not per key, tiers, model, actual AI Studio; no guarantee; free-tier not assume; paid tier setup. Do not hardcode old Gemini model names. 

**Privacy:** do not send secrets/raw tokens; org-scoped minimal data; redact; provider retention check; no fabricated. 

**Endpoint categories:** Gemini generate content / interactions, function calling, structured output; no direct external API for app DB. Exact Java API version must be pinned in Phase 2. `NOT VERIFIED`. 

## 3. Primary integration 2 — Telegram Bot API

**Status `PROPOSED`; `NOT IMPLEMENTED`.** `CampaignChannel.TELEGRAM`, `TELEGRAM`, `utmSource=telegram`, `Telegram` hints not bot. No `api.telegram.org`, no `sendMessage`, no `TELEGRAM_BOT_TOKEN`. 

**Official Telegram docs observed:** https://core.telegram.org/bots ; https://core.telegram.org/bots/api ; https://core.telegram.org/bots/faq ; `sendMessage`. **BotFather** create token; token secret `TELEGRAM_BOT_TOKEN`; server-only. **HTTPS**; `POST /bot<token>/sendMessage`; `GET/POST`, JSON/form; on success `ok=true`, `result` `Message`. `sendMessage` `chat_id`,`text` 1-4096; optional formatting; no sensitive. `chat_id` integer/string; **user must contact bot first / recipient verified**; no cold outreach; no fake. 

**Notifications:** `sendApprovedTelegramNotification`, `scheduleOperationalReminder`, `AgentNotificationService`. Durable outbox. `PENDING,PROCESSING,SENT,FAILED,RETRYING`. Only `SENT` after `ok=true,result`. No provider result no success. `sendApproved...` after explicit approval + permission + recipient org + notification preferences. No auto external. 

**Rate limits official:** ~1 msg/sec per chat; 20/min group; ~30/sec bulk; `429`, `retry_after`, `retry_after` seconds; global limiter + per-chat; optional paid broadcast not P0; **no paid broadcasts**; no `allow_paid_broadcast`. Current app no Telegram rate limiter. No unofficial `CampaignChannel`. 

**Development:** test bot + test chat; no real recipient in Phase1; `NOT VERIFIED`. `TELEGRAM_DEFAULT_CHAT_ID` optional server. 

## 4. Existing Google OAuth

`GoogleIntegrationService`, `GoogleOAuthClient`, `GoogleCredential`, `EncryptionService`, `GOOGLE_CLIENT_ID`,`GOOGLE_CLIENT_SECRET`,`GOOGLE_REDIRECT_URI`, `app.google`. OAuth authorization `https://accounts.google.com/o/oauth2/v2/auth`, token `https://oauth2.googleapis.com/token`, userinfo; offline access; PKCE S256; single-use `oauthState`, 15m; `initiatingUserId`; `consumeOauthState`; `access_type=offline`,`prompt=consent`; **encrypted access/refresh AES-256-GCM**; no tokens in responses; per org+website; `WEBSITE_MANAGE`,`ANALYTICS_VIEW`,`ORG_VIEW`. Reuse. 

**Scopes currently requested:** `openid`,`email`, GA4 readonly `https://www.googleapis.com/auth/analytics.readonly`, GSC readonly `https://www.googleapis.com/auth/webmasters.readonly`. No write GA4, no Google Calendar, no GA4 admin, no `webmasters`. No need add scope for proposed read-only agent. No `Google Site Kit`. 

**Token refresh:** `getValidAccessToken`, expiry-120s, `refreshAccessToken`; no token-refresh locking; no invalidation `invalid_grant` full; Phase2. No raw logging (current logs body on Google failure, should redact in Phase2). `auditService` argument order bug observed; fix. 

**GA4:** `GoogleAnalyticsSnapshot`, `GoogleAnalyticsSnapshotRepository`, `GoogleOAuthClient.fetchGa4DailyMetrics`, `GoogleIntegrationService.syncAnalytics`, `GET /analytics/overview`. `GA4_BASE_URL=https://analyticsdata.googleapis.com/v1beta`, `runReport`, `analyticsadmin.googleapis.com/v1beta/accountSummaries`. Sessions,totalUsers,screenPageViews,bounceRate; `analytics.readonly`. `ANALYTICS_VIEW`. Real snapshot + no live. **`lastGa4SyncAt` not currently set; data freshness output must not claim.** Current `getOverview` missing days zeros; agent `unknown` not zero. **Official GA4 quotas** core tokens property day/hour/project hour, concurrent 10, server error; `returnPropertyQuota`, caching; no invented. 

**GSC:** `GoogleSearchConsoleSnapshot`, `GoogleOAuthClient.fetchGscDailyMetrics`, `searchAnalytics/query`, `webmasters.readonly`, `ANALYTICS_VIEW`, org+website; clicks/impressions/ctr/position, `rowLimit=1000`, no `startRow` complete; **not `URL Inspection`**. **`lastGscSyncAt` not currently set.** provider empty-on-error. Official GSC quotas + OAuth; Search Analytics not all rows; no claim. 

**Google Calendar optional `NOT IMPLEMENTED`.** No scope; not P0. 

## 5. Existing Google Tag Manager / conversion tracking

`TrackingConfigurationController`,`TrackingConfigurationService`,`PublicTrackingController`,`ConversionEventController`,`ConversionEventService`,`GtmIdValidator`,`frontend gtm-loader`,`data-layer`, `V21`. `TRACKING_VIEW`,`TRACKING_MANAGE`,`CONVERSION_VIEW`,`CONVERSION_MANAGE`. `getConversionSummary` reuse. `PURCHASE`,`QUALIFIED_LEAD` server-authoritative; public cannot record purchase/qualified; `LeadQualifiedEvent`. No Gemini event execution. No Google Site Kit. No Telegram. 

## 6. Existing WordPress/CMS

`WordPressConnectionController`,`WordPressContentController`,`WordPressConnectionService`,`WordPressContentService`,`WordPressSyncService`,`WordPressRestClient`,`WordPressUrlValidator`,`CmsConnection`,`CmsSyncLog`,`CmsProvider.WORDPRESS`,`V20`,`CMS_VIEW`,`CMS_MANAGE`,`CMS_PUBLISH`, AES-256-GCM app password, SSRF, production HTTPS/no loopback. Reuse. **No agent CMS publishing P0; no `create...` tool for CMS in proposed list; no live WordPress. No Joomla/Shopify/SiteKit.** 

## 7. Chapa billing (no agent payment automation)

`BillingController`,`BillingService`,`ChapaClient`,`PaymentReconciliationService`,`ScheduledSubscriptionService`,`PaymentTransaction`,`OrganizationSubscription`, `CHAPA_SECRET_KEY`,`CHAPA_WEBHOOK_SECRET`, `V22/V23`. Real payments server verify; no agent tool to charge/adjust; no ad spend. No live Chapa verification in Phase1. Not part of `getMarketingReports` verified revenue unless actual revenue provenance. 

## 8. SMTP + durable email

`DefaultEmailDelivery`,`EmailDelivery`,`LoggingInvitationDelivery`,`DevInvitationDelivery`,`UserTokenService`,`spring.mail`,`MAIL_*`,`SPRING_MAIL_*`,`MAIL_FROM`,`MAIL_FROM_NAME` in example but not bound, `app.mail.from-address`. Current SMTP errors swallowed + simulated fallback + no retry + no prod SMTP validation + no outbox. **Agent proactive notifications not P0 until `07`,`05` email outbox requirements implemented.** Telegram independent. No real SMTP verified. 

## 9. Current repository integration configuration (not live)

Existing env names: `OPENAI_API_KEY`,`OPENAI_MODEL`,`OPENAI_BASE_URL`, `GOOGLE_CLIENT_ID`,`GOOGLE_CLIENT_SECRET`,`GOOGLE_REDIRECT_URI`, `ENCRYPTION_KEY`,`JWT_SECRET`, `MAIL_*`,`SPRING_MAIL_*`,`MAIL_FROM`,`MAIL_FROM_NAME`, `CHAPA_*`, WordPress `WORDPRESS_*`, `CORS_ALLOWED_ORIGINS`, `FRONTEND_URL`,`NEXT_PUBLIC_API_BASE_URL`. No `GEMINI*`,`TELEGRAM*`,`AGENT*`,`GOOGLE_CALENDAR*`. `verify-providers.mjs` currently checks OpenAI api.openai.com, Chapa, Google OAuth, SMTP; **no Gemini, Telegram, Calendar, GA4/GSC, WordPress, CMS**. `OPENAI_BASE_URL` current app, verify script `api.openai.com` not full OpenAI-compatible; Phase2 honest. 

## 10. Proposed development setup + production (not implemented)

Phase2 docs only later. `GEMINI_API_KEY`, `GEMINI_MODEL`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_DEFAULT_CHAT_ID`, `AGENT_ENABLED`, `AGENT_MAX_TOOL_CALLS`, `AGENT_MAX_EXECUTION_SECONDS`, `AGENT_APPROVAL_REQUIRED`, optional `GOOGLE_CALENDAR...`; **names can change to existing `app.*` convention; no real values in `.env.example`; no `NEXT_PUBLIC_*`; production `StartupValidator`.** Existing `ENCRYPTION_KEY`. 

## 11. Required provider verification (`NOT VERIFIED` Phase1)

Gemini real request + function call + structured output; Telegram `getMe` + `sendMessage` test chat + `429`; Google OAuth callback + GA4 + GSC real; Chapa sandbox; SMTP; WordPress; optional Calendar; no mocked→live. 
