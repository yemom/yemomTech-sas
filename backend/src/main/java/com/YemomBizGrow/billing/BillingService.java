package com.YemomBizGrow.billing;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.billing.dto.BillingHistoryResponse;
import com.YemomBizGrow.billing.dto.InitializePaymentRequest;
import com.YemomBizGrow.billing.dto.InitializePaymentResponse;
import com.YemomBizGrow.billing.dto.OrganizationSubscriptionResponse;
import com.YemomBizGrow.billing.dto.PaymentTransactionResponse;
import com.YemomBizGrow.billing.dto.SubscriptionPlanResponse;
import com.YemomBizGrow.billing.dto.VerifyPaymentResponse;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BillingService {

    private static final Logger log = LoggerFactory.getLogger(BillingService.class);

    private final SubscriptionPlanRepository planRepository;
    private final OrganizationSubscriptionRepository subscriptionRepository;
    private final PaymentTransactionRepository transactionRepository;
    private final BillingHistoryRepository historyRepository;
    private final AccessControlService accessControlService;
    private final AuditService auditService;
    private final ChapaClient chapaClient;
    private final ObjectMapper objectMapper;

    public BillingService(
            SubscriptionPlanRepository planRepository,
            OrganizationSubscriptionRepository subscriptionRepository,
            PaymentTransactionRepository transactionRepository,
            BillingHistoryRepository historyRepository,
            AccessControlService accessControlService,
            AuditService auditService,
            ChapaClient chapaClient,
            ObjectMapper objectMapper
    ) {
        this.planRepository = planRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.transactionRepository = transactionRepository;
        this.historyRepository = historyRepository;
        this.accessControlService = accessControlService;
        this.auditService = auditService;
        this.chapaClient = chapaClient;
        this.objectMapper = objectMapper;
    }

    /**
     * Lists all active subscription plans.
     */
    @Transactional(readOnly = true)
    public List<SubscriptionPlanResponse> getPlans() {
        return planRepository.findAllByIsActiveTrueOrderBySortOrderAsc()
                .stream()
                .map(SubscriptionPlanResponse::from)
                .toList();
    }

    /**
     * Retrieves the current organization subscription.
     * If no record exists, bootstraps a Free plan subscription.
     */
    @Transactional
    public OrganizationSubscriptionResponse getSubscription(UUID orgId, UUID actorUserId) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_VIEW);

        OrganizationSubscription subscription = subscriptionRepository.findByOrganizationId(orgId)
                .orElseGet(() -> createDefaultFreeSubscription(orgId));

        return OrganizationSubscriptionResponse.from(subscription);
    }

    /**
     * Initializes a payment checkout session with Chapa or immediate free tier activation.
     */
    @Transactional
    public InitializePaymentResponse initializePayment(
            UUID orgId,
            InitializePaymentRequest request,
            UUID actorUserId,
            String actorEmail
    ) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_UPDATE);

        SubscriptionPlan targetPlan = planRepository.findBySlug(request.planSlug())
                .orElseThrow(() -> new NotFoundException("Plan not found: " + request.planSlug()));

        // Reject unknown / inactive plans (cannot select a deactivated tier).
        if (!targetPlan.isActive()) {
            throw new BadRequestException("Plan is not available for selection: " + targetPlan.getSlug());
        }

        // Lock the subscription row for the duration of this change (concurrency safety);
        // optimistic @Version on OrganizationSubscription additionally rejects concurrent writers.
        OrganizationSubscription currentSub = subscriptionRepository.findByOrganizationIdForUpdate(orgId)
                .or(() -> subscriptionRepository.findByOrganizationId(orgId))
                .orElseGet(() -> createDefaultFreeSubscription(orgId));

        SubscriptionPlan currentPlan = currentSub.getPlan();
        boolean activePaid = currentSub.isActivePaid();
        int currentTier = currentPlan != null ? currentPlan.getSortOrder() : 0;
        int targetTier = targetPlan.getSortOrder();
        boolean targetFree = targetPlan.getPriceEtb().compareTo(BigDecimal.ZERO) == 0;

        /* ---------- DOWNGRADE SEMANTICS (never silently downgrade an active paid plan) ---------- */
        if (activePaid && (targetFree || targetTier < currentTier)) {
            // Scheduled downgrade at end of current paid period; entitlements preserved until effective date.
            scheduleDowngrade(currentSub, targetPlan, targetFree ? ScheduledChangeType.DOWNGRADE_TO_FREE
                    : ScheduledChangeType.DOWNGRADE_PAID, actorUserId, orgId);
            return new InitializePaymentResponse(
                    request.returnUrl() != null ? request.returnUrl() : "/workspace/settings",
                    "scheduled_downgrade",
                    BigDecimal.ZERO,
                    "ETB",
                    targetPlan.getName()
            );
        }

        /* ---------- FREE target on a non-paid subscription: immediate, no payment ---------- */
        if (targetFree) {
            currentSub.setPlan(targetPlan);
            currentSub.setStatus(SubscriptionStatus.ACTIVE);
            currentSub.setCurrentPeriodStart(Instant.now());
            currentSub.setCurrentPeriodEnd(null);
            clearScheduledChange(currentSub);
            subscriptionRepository.save(currentSub);

            recordBillingHistory(orgId, null, currentSub.getId(), BillingEventType.PLAN_CHANGED,
                    "Switched to Free plan", BigDecimal.ZERO);
            auditService.record(actorUserId, orgId, AuditAction.SUBSCRIPTION_DOWNGRADED,
                    "SubscriptionPlan", targetPlan.getId(),
                    Map.of("plan", targetPlan.getSlug(), "amount", 0, "reason", "not_on_paid_plan"));

            return new InitializePaymentResponse(
                    request.returnUrl() != null ? request.returnUrl() : "/workspace/settings",
                    "free_plan_switch",
                    BigDecimal.ZERO,
                    "ETB",
                    targetPlan.getName()
            );
        }

        /* ---------- Paid target. Reaching here means upgrade or same tier (not a downgrade of an active paid plan). ---------- */
        // Reject re-selecting a strictly lower tier unless scheduling above applied; defensive guard.
        if (activePaid && targetTier < currentTier) {
            throw new BadRequestException("Invalid plan transition: cannot downgrade an active paid subscription without scheduling.");
        }

        // Generate a cryptographically unique transaction reference
        String txRef = "bg_" + orgId.toString().substring(0, 8) + "_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 6);

        PaymentTransaction tx = new PaymentTransaction();
        tx.setOrganizationId(orgId);
        tx.setSubscription(currentSub);
        tx.setPlan(targetPlan);
        tx.setTxRef(txRef);
        tx.setAmountEtb(targetPlan.getPriceEtb());
        tx.setCurrency("ETB");
        tx.setStatus(PaymentStatus.PENDING);
        tx.setProvider(PaymentProvider.CHAPA);
        tx.setInitiatedByUserId(actorUserId);
        tx.setReturnUrl(request.returnUrl());
        tx.setIdempotencyKey(txRef);

        ChapaClient.ChapaInitializeResult initResult = chapaClient.initialize(
                targetPlan.getPriceEtb(),
                "ETB",
                actorEmail,
                "YemomBizGrow",
                "Customer",
                txRef,
                null,
                request.returnUrl(),
                "YemomBizGrow " + targetPlan.getName() + " Plan",
                "Subscription for " + targetPlan.getName() + " (" + targetPlan.getPriceEtb() + " ETB)"
        );

        if (!initResult.success()) {
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason(initResult.message());
            transactionRepository.save(tx);
            throw new BadRequestException("Failed to initialize Chapa payment: " + initResult.message());
        }

        tx.setCheckoutUrl(initResult.checkoutUrl());
        transactionRepository.save(tx);

        auditService.record(actorUserId, orgId, AuditAction.PAYMENT_INITIALIZED,
                "PaymentTransaction", tx.getId(),
                Map.of("txRef", txRef, "plan", targetPlan.getSlug(), "amount", targetPlan.getPriceEtb().doubleValue()));

        return new InitializePaymentResponse(
                initResult.checkoutUrl(),
                txRef,
                targetPlan.getPriceEtb(),
                "ETB",
                targetPlan.getName()
        );
    }

    /**
     * Verifies payment completion server-side via Chapa verification API.
     * Enforces amount and currency equality.
     */
    @Transactional
    public VerifyPaymentResponse verifyPayment(UUID orgId, String txRef, UUID actorUserId) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_VIEW);

        PaymentTransaction tx = transactionRepository.findByTxRefAndOrganizationIdForUpdate(txRef, orgId)
                .orElseGet(() -> transactionRepository.findByTxRefAndOrganizationId(txRef, orgId)
                        .orElseThrow(() -> new NotFoundException("Payment transaction not found: " + txRef)));

        // Idempotency check: if already SUCCESS, return cached success
        if (tx.getStatus() == PaymentStatus.SUCCESS) {
            return new VerifyPaymentResponse(
                    tx.getTxRef(),
                    PaymentStatus.SUCCESS,
                    tx.getAmountEtb(),
                    tx.getCurrency(),
                    tx.getPlan() != null ? tx.getPlan().getName() : "Subscription",
                    tx.getVerifiedAt(),
                    "Payment already verified and subscription is active"
            );
        }

        ChapaClient.ChapaVerifyResult verifyResult = chapaClient.verify(txRef);

        // Strict fail-closed verification, BUT distinguish transient provider
        // errors from definitive payment failure (no silent FAILED on outage).
        if (!verifyResult.success() || !"success".equalsIgnoreCase(verifyResult.status())) {
            if ("pending".equalsIgnoreCase(verifyResult.status())) {
                tx.setStatus(PaymentStatus.PENDING);
                tx.setLastProviderStatus(verifyResult.status());
                transactionRepository.save(tx);
                return new VerifyPaymentResponse(txRef, PaymentStatus.PENDING, tx.getAmountEtb(), tx.getCurrency(),
                        tx.getPlan() != null ? tx.getPlan().getName() : "Subscription", null, "Payment pending; not yet verified");
            }
            if (verifyResult.transientFailure()) {
                tx.setStatus(PaymentStatus.REQUIRES_RECONCILIATION);
                tx.setFailureReason("Temporary provider error; recoverable: " + verifyResult.message());
                tx.setLastProviderStatus(verifyResult.status());
                tx.setRetryCount(tx.getRetryCount() + 1);
                transactionRepository.save(tx);
                recordBillingHistory(orgId, tx.getId(), null, BillingEventType.PAYMENT_FAILED,
                        "Temporary provider error; reconciliation required: " + verifyResult.message(), tx.getAmountEtb());
                return new VerifyPaymentResponse(txRef, PaymentStatus.REQUIRES_RECONCILIATION, tx.getAmountEtb(), tx.getCurrency(),
                        tx.getPlan() != null ? tx.getPlan().getName() : "Subscription", null, "Temporary provider error; will reconcile. Not a definitive payment failure.");
            }
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Provider verification failed: " + verifyResult.message());
            tx.setLastProviderStatus(verifyResult.status());
            transactionRepository.save(tx);
            recordBillingHistory(orgId, tx.getId(), null, BillingEventType.PAYMENT_FAILED,
                    "Payment failed: " + verifyResult.message(), tx.getAmountEtb());
            auditService.record(actorUserId, orgId, AuditAction.PAYMENT_FAILED,
                    "PaymentTransaction", tx.getId(),
                    Map.of("txRef", txRef, "reason", verifyResult.message()));
            return new VerifyPaymentResponse(txRef, PaymentStatus.FAILED, tx.getAmountEtb(), tx.getCurrency(),
                    tx.getPlan() != null ? tx.getPlan().getName() : "Subscription", null,
                    "Payment verification failed: " + verifyResult.message());
        }

        if (verifyResult.amount() == null || verifyResult.amount().compareTo(tx.getAmountEtb()) != 0) {
            tx.setStatus(PaymentStatus.FAILED);
            String msg = "Payment amount mismatch or missing: expected " + tx.getAmountEtb() + " but got " + verifyResult.amount();
            tx.setFailureReason(msg);
            transactionRepository.save(tx);
            log.warn("Security Alert: {}", msg);
            return new VerifyPaymentResponse(txRef, PaymentStatus.FAILED, tx.getAmountEtb(), tx.getCurrency(),
                    tx.getPlan().getName(), null, msg);
        }

        if (verifyResult.currency() == null || !verifyResult.currency().equalsIgnoreCase(tx.getCurrency())) {
            tx.setStatus(PaymentStatus.FAILED);
            String msg = "Payment currency mismatch or missing: expected " + tx.getCurrency() + " but got " + verifyResult.currency();
            tx.setFailureReason(msg);
            transactionRepository.save(tx);
            log.warn("Security Alert: {}", msg);
            return new VerifyPaymentResponse(txRef, PaymentStatus.FAILED, tx.getAmountEtb(), tx.getCurrency(),
                    tx.getPlan().getName(), null, msg);
        }

        if (verifyResult.txRef() == null || !verifyResult.txRef().equals(tx.getTxRef())) {
            tx.setStatus(PaymentStatus.FAILED);
            String msg = "Payment txRef mismatch: expected " + tx.getTxRef() + " but got " + verifyResult.txRef();
            tx.setFailureReason(msg);
            transactionRepository.save(tx);
            log.warn("Security Alert: {}", msg);
            return new VerifyPaymentResponse(txRef, PaymentStatus.FAILED, tx.getAmountEtb(), tx.getCurrency(),
                    tx.getPlan().getName(), null, msg);
        }

        if (verifyResult.chapaTransactionId() == null || verifyResult.chapaTransactionId().isBlank()) {
            tx.setStatus(PaymentStatus.FAILED);
            String msg = "Payment provider transaction identity missing or invalid";
            tx.setFailureReason(msg);
            transactionRepository.save(tx);
            log.warn("Security Alert: {}", msg);
            return new VerifyPaymentResponse(txRef, PaymentStatus.FAILED, tx.getAmountEtb(), tx.getCurrency(),
                    tx.getPlan().getName(), null, msg);
        }

        // All validation passed ΓÇö mark as successful and activate subscription
        tx.setStatus(PaymentStatus.SUCCESS);
        tx.setVerifiedAt(Instant.now());
        tx.setChapaTransactionId(verifyResult.chapaTransactionId() != null ? verifyResult.chapaTransactionId() : txRef);
        transactionRepository.save(tx);

        // Update organization subscription (concurrency-safe; never regress a newer period)
        OrganizationSubscription sub = subscriptionRepository.findByOrganizationId(orgId)
                .orElseGet(() -> createDefaultFreeSubscription(orgId));

        applyPaidActivation(sub, tx, orgId);
        subscriptionRepository.save(sub);

        recordBillingHistory(orgId, tx.getId(), sub.getId(), BillingEventType.PAYMENT_SUCCESS,
                "Payment of " + tx.getAmountEtb() + " ETB succeeded via Chapa. Upgraded to " + tx.getPlan().getName(),
                tx.getAmountEtb());

        recordBillingHistory(orgId, tx.getId(), sub.getId(), BillingEventType.SUBSCRIPTION_UPGRADED,
                "Subscription upgraded to " + tx.getPlan().getName() + " plan",
                tx.getAmountEtb());

        auditService.record(actorUserId, orgId, AuditAction.PAYMENT_COMPLETED,
                "PaymentTransaction", tx.getId(),
                Map.of("txRef", txRef, "plan", tx.getPlan().getSlug(), "amount", tx.getAmountEtb().doubleValue()));
        auditService.record(actorUserId, orgId, AuditAction.SUBSCRIPTION_UPGRADED,
                "SubscriptionPlan", tx.getPlan().getId(),
                Map.of("newPlan", tx.getPlan().getSlug()));

        return new VerifyPaymentResponse(
                tx.getTxRef(),
                PaymentStatus.SUCCESS,
                tx.getAmountEtb(),
                tx.getCurrency(),
                tx.getPlan().getName(),
                tx.getVerifiedAt(),
                "Payment verified successfully! Welcome to the " + tx.getPlan().getName() + " plan."
        );
    }

    /**
     * Handles webhook notification from Chapa with signature and payload verification.
     */
    @Transactional
    public void handleWebhook(String signature, String rawBody) {
        if (!chapaClient.validateWebhookSignature(signature, rawBody)) {
            log.warn("Invalid Chapa webhook signature received");
            throw new BadRequestException("Invalid webhook signature");
        }

        // Parse first, and only the parsing: a payload we cannot read is a
        // client error, while a failure while processing a well-formed payload
        // is a server-side problem. Conflating the two produced the misleading
        // "Malformed webhook payload" for real processing failures.
        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (JsonProcessingException e) {
            log.warn("Chapa webhook payload could not be parsed: {}", e.getMessage());
            throw new BadRequestException("Malformed webhook payload");
        }

        String extractedRef = root.path("data").path("tx_ref").asText("");
        final String webhookTxRef = extractedRef.isBlank() ? root.path("tx_ref").asText("") : extractedRef;

        if (webhookTxRef.isBlank()) {
            log.warn("Chapa webhook missing tx_ref in payload");
            return;
        }

        PaymentTransaction tx = transactionRepository.findByTxRefForUpdate(webhookTxRef)
                .orElseGet(() -> transactionRepository.findByTxRef(webhookTxRef).orElse(null));
        if (tx == null) {
            log.warn("Chapa webhook received for unknown txRef: {}", webhookTxRef);
            return;
        }

        // Webhook replay attack protection / idempotency & state downgrade prevention
        if (tx.getStatus() == PaymentStatus.SUCCESS) {
            log.info("Chapa webhook txRef {} already marked SUCCESS, skipping duplicate activation", webhookTxRef);
            return;
        }

        // Server-side verification with Chapa before activating subscription
        ChapaClient.ChapaVerifyResult verifyResult = chapaClient.verify(webhookTxRef);
        if (!verifyResult.success() || !"success".equalsIgnoreCase(verifyResult.status())) {
            log.warn("Chapa server verification failed for webhook txRef {}: {}", webhookTxRef, verifyResult.message());
            if (verifyResult.transientFailure()) {
                tx.setStatus(PaymentStatus.REQUIRES_RECONCILIATION);
                tx.setFailureReason("Temporary provider error; reconciliation required: " + verifyResult.message());
                tx.setRetryCount(tx.getRetryCount() + 1);
                transactionRepository.save(tx);
                return;
            }
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Server verification failed: " + verifyResult.message());
            transactionRepository.save(tx);
            return;
        }

        // Fail-closed: require valid, non-null, exact amount from server verification
        if (verifyResult.amount() == null || verifyResult.amount().compareTo(tx.getAmountEtb()) != 0) {
            log.error("Server verified amount mismatch or missing for txRef {}: expected {} but got {}", webhookTxRef, tx.getAmountEtb(), verifyResult.amount());
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Verified amount mismatch or missing");
            transactionRepository.save(tx);
            return;
        }

        // Fail-closed: require valid, non-blank, exact currency from server verification
        if (verifyResult.currency() == null || !verifyResult.currency().equalsIgnoreCase(tx.getCurrency())) {
            log.error("Server verified currency mismatch or missing for txRef {}: expected {} but got {}", webhookTxRef, tx.getCurrency(), verifyResult.currency());
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Verified currency mismatch or missing");
            transactionRepository.save(tx);
            return;
        }

        // Fail-closed: verify matching txRef
        if (verifyResult.txRef() == null || !verifyResult.txRef().equals(tx.getTxRef())) {
            log.error("Server verified txRef mismatch for txRef {}: got {}", webhookTxRef, verifyResult.txRef());
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Verified txRef mismatch");
            transactionRepository.save(tx);
            return;
        }

        // Fail-closed: verify provider transaction identity
        if (verifyResult.chapaTransactionId() == null || verifyResult.chapaTransactionId().isBlank()) {
            log.error("Server verified chapaTransactionId missing for txRef {}", webhookTxRef);
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Verified provider transaction ID missing");
            transactionRepository.save(tx);
            return;
        }

        tx.setStatus(PaymentStatus.SUCCESS);
        tx.setVerifiedAt(Instant.now());
        tx.setChapaTransactionId(verifyResult.chapaTransactionId());
        transactionRepository.save(tx);

        OrganizationSubscription sub = subscriptionRepository.findByOrganizationId(tx.getOrganizationId())
                .orElseGet(() -> createDefaultFreeSubscription(tx.getOrganizationId()));

        // Idempotent + out-of-order safe activation (applyPaidActivation refuses regressions).
        applyPaidActivation(sub, tx, tx.getOrganizationId());
        subscriptionRepository.save(sub);

        recordBillingHistory(tx.getOrganizationId(), tx.getId(), sub.getId(), BillingEventType.PAYMENT_SUCCESS,
                "Webhook confirmed payment of " + tx.getAmountEtb() + " ETB for " + tx.getPlan().getName(),
                tx.getAmountEtb());

        log.info("Chapa webhook successfully verified and applied payment for txRef: {}", webhookTxRef);
    }

    /**
     * Cancels an active organization subscription at the end of the billing period.
     */
    @Transactional
    public OrganizationSubscriptionResponse cancelSubscription(UUID orgId, UUID actorUserId) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_UPDATE);

        OrganizationSubscription sub = subscriptionRepository.findByOrganizationId(orgId)
                .orElseThrow(() -> new NotFoundException("No active subscription found"));

        sub.setCancelAtPeriodEnd(true);
        sub.setCancelledAt(Instant.now());
        OrganizationSubscription saved = subscriptionRepository.save(sub);

        recordBillingHistory(orgId, null, sub.getId(), BillingEventType.SUBSCRIPTION_CANCELLED,
                "Subscription scheduled for cancellation at period end", BigDecimal.ZERO);

        auditService.record(actorUserId, orgId, AuditAction.SUBSCRIPTION_CANCELLED,
                "OrganizationSubscription", sub.getId(),
                Map.of("plan", sub.getPlan().getSlug()));

        return OrganizationSubscriptionResponse.from(saved);
    }

    /**
     * Lists paginated payment transactions for an organization.
     */
    @Transactional(readOnly = true)
    public Page<PaymentTransactionResponse> getTransactions(UUID orgId, UUID actorUserId, Pageable pageable) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_VIEW);
        return transactionRepository.findAllByOrganizationIdOrderByCreatedAtDesc(orgId, pageable)
                .map(PaymentTransactionResponse::from);
    }

    /**
     * Lists paginated billing event history for an organization.
     */
    @Transactional(readOnly = true)
    public Page<BillingHistoryResponse> getHistory(UUID orgId, UUID actorUserId, Pageable pageable) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_VIEW);
        return historyRepository.findAllByOrganizationIdOrderByCreatedAtDesc(orgId, pageable)
                .map(BillingHistoryResponse::from);
    }

    /**
     * Cancels a previously scheduled downgrade before it takes effect; paid entitlements unchanged.
     */
    @Transactional
    public OrganizationSubscriptionResponse cancelScheduledDowngrade(UUID orgId, UUID actorUserId) {
        accessControlService.requirePermission(actorUserId, orgId, Permission.ORG_UPDATE);

        OrganizationSubscription sub = subscriptionRepository.findByOrganizationIdForUpdate(orgId)
                .orElseThrow(() -> new NotFoundException("No active subscription found"));

        if (!sub.hasScheduledChange()) {
            throw new BadRequestException("No scheduled downgrade to cancel");
        }

        String scheduledSlug = sub.getScheduledPlan() != null ? sub.getScheduledPlan().getSlug() : null;
        clearScheduledChange(sub);
        OrganizationSubscription saved = subscriptionRepository.save(sub);

        recordBillingHistory(orgId, null, sub.getId(), BillingEventType.SUBSCRIPTION_DOWNGRADE_CANCELLED,
                "Scheduled downgrade cancelled; paid entitlements retained", BigDecimal.ZERO);
        auditService.record(actorUserId, orgId, AuditAction.SUBSCRIPTION_DOWNGRADE_CANCELLED,
                "OrganizationSubscription", sub.getId(), Map.of("scheduledPlan", String.valueOf(scheduledSlug)));

        return OrganizationSubscriptionResponse.from(saved);
    }

    /** System reconciliation for transient provider failures (no caller auth; bounded retry). */
    @Transactional
    public void reconcileTransaction(String txRef) {
        PaymentTransaction tx = transactionRepository.findByTxRefForUpdate(txRef).orElse(null);
        if (tx == null || tx.getStatus() == PaymentStatus.SUCCESS) return;
        ChapaClient.ChapaVerifyResult v = chapaClient.verify(txRef);
        tx.setLastReconciliationAt(Instant.now());
        tx.setLastProviderStatus(v.status());
        if (v.success() && "success".equalsIgnoreCase(v.status())
                && v.amount() != null && v.amount().compareTo(tx.getAmountEtb()) == 0
                && v.currency() != null && v.currency().equalsIgnoreCase(tx.getCurrency())
                && v.txRef() != null && v.txRef().equals(tx.getTxRef())
                && v.chapaTransactionId() != null && !v.chapaTransactionId().isBlank()) {
            tx.setStatus(PaymentStatus.SUCCESS);
            tx.setVerifiedAt(Instant.now());
            tx.setChapaTransactionId(v.chapaTransactionId());
            transactionRepository.save(tx);
            OrganizationSubscription sub = subscriptionRepository.findByOrganizationId(tx.getOrganizationId())
                    .orElseGet(() -> createDefaultFreeSubscription(tx.getOrganizationId()));
            applyPaidActivation(sub, tx, tx.getOrganizationId());
            subscriptionRepository.save(sub);
            return;
        }
        if (v.transientFailure()) {
            tx.setRetryCount(tx.getRetryCount() + 1);
            // bounded retry; remain recoverable, never silently FAILED
            tx.setStatus(PaymentStatus.REQUIRES_RECONCILIATION);
            tx.setNextRetryAt(Instant.now().plusSeconds(Math.min(3600, 30L * (1L << Math.min(10, tx.getRetryCount())))));
        } else if (!"pending".equalsIgnoreCase(v.status())) {
            // definitive unsuccessful / invalid -> FAILED only when provider says so
            tx.setStatus(PaymentStatus.FAILED);
            tx.setFailureReason("Reconciliation: definitive failure: " + v.message());
        }
        transactionRepository.save(tx);
    }

    // --- Internal Helpers ---

    /** Schedule a downgrade at the end of the current paid period; do NOT alter current plan/entitlements now. */
    private void scheduleDowngrade(OrganizationSubscription sub, SubscriptionPlan target, ScheduledChangeType type,
                                   UUID actorUserId, UUID orgId) {
        Instant effective = sub.getCurrentPeriodEnd() != null ? sub.getCurrentPeriodEnd() : Instant.now();
        sub.setScheduledPlan(target);
        sub.setScheduledChangeAt(effective);
        sub.setScheduledChangeType(type);
        sub.setScheduledChangeRequestedBy(actorUserId);
        // current plan, status, period, paid entitlements intentionally untouched
        subscriptionRepository.save(sub);

        recordBillingHistory(orgId, null, sub.getId(), BillingEventType.SUBSCRIPTION_DOWNGRADE_SCHEDULED,
                "Downgrade to " + target.getSlug() + " scheduled for " + effective + "; paid entitlements preserved until then",
                BigDecimal.ZERO);
        auditService.record(actorUserId, orgId, AuditAction.SUBSCRIPTION_DOWNGRADE_SCHEDULED,
                "OrganizationSubscription", sub.getId(),
                Map.of("scheduledPlan", target.getSlug(), "effectiveAt", effective.toString(), "type", type.name(),
                        "currentPlan", sub.getPlan() != null ? sub.getPlan().getSlug() : "none"));
    }

    private void clearScheduledChange(OrganizationSubscription sub) {
        sub.setScheduledPlan(null);
        sub.setScheduledChangeAt(null);
        sub.setScheduledChangeType(null);
        sub.setScheduledChangeRequestedBy(null);
    }

    /** Apply a verified paid activation without regressing newer period state. */
    private void applyPaidActivation(OrganizationSubscription sub, PaymentTransaction tx, UUID orgId) {
        Instant now = Instant.now();
        Instant proposedEnd = now.plus(30, ChronoUnit.DAYS);

        Instant start = now;
        if (sub.getCurrentPeriodStart() != null && sub.getCurrentPeriodStart().isAfter(now)) {
            start = sub.getCurrentPeriodStart();
        }
        Instant end = proposedEnd;
        if (sub.getCurrentPeriodEnd() != null && sub.getCurrentPeriodEnd().isAfter(now)
                && sub.getCurrentPeriodEnd().isAfter(proposedEnd)) {
            end = sub.getCurrentPeriodEnd(); // never shorten a paid period
        }

        sub.setPlan(tx.getPlan());
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodStart(start);
        sub.setCurrentPeriodEnd(end);
        sub.setCancelledAt(null);
        sub.setCancelAtPeriodEnd(false);
        clearScheduledChange(sub);
    }

    private OrganizationSubscription createDefaultFreeSubscription(UUID orgId) {
        SubscriptionPlan freePlan = planRepository.findBySlug("free")
                .orElseGet(() -> {
                    SubscriptionPlan defaultPlan = new SubscriptionPlan();
                    defaultPlan.setName("Free");
                    defaultPlan.setSlug("free");
                    defaultPlan.setDescription("Default free tier");
                    defaultPlan.setPriceEtb(BigDecimal.ZERO);
                    defaultPlan.setBillingInterval(BillingInterval.MONTHLY);
                    defaultPlan.setMaxWebsites(1);
                    defaultPlan.setMaxMembers(3);
                    defaultPlan.setMaxLeads(200);
                    defaultPlan.setMaxCampaigns(1);
                    return planRepository.save(defaultPlan);
                });

        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setOrganizationId(orgId);
        sub.setPlan(freePlan);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodStart(Instant.now());
        subscriptionRepository.save(sub);
        return sub;
    }

    private void recordBillingHistory(
            UUID orgId,
            UUID transactionId,
            UUID subscriptionId,
            BillingEventType eventType,
            String description,
            BigDecimal amountEtb
    ) {
        BillingHistory h = new BillingHistory();
        h.setOrganizationId(orgId);
        h.setTransactionId(transactionId);
        h.setSubscriptionId(subscriptionId);
        h.setEventType(eventType);
        h.setDescription(description);
        h.setAmountEtb(amountEtb);
        historyRepository.save(h);
    }
}
