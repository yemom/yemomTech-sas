package com.YemomBizGrow.billing;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/**
 * Applies scheduled subscription changes at their authorized effective date:
 * scheduled downgrades, scheduled cancellations, and expiration of paid periods
 * that were not renewed. Runs concurrency-safely (pessimistic lock + optimistic
 * {@code @Version}) and is idempotent. Renewal itself is a verified Chapa
 * payment that extends {@code currentPeriodEnd}; this job never shortens it.
 */
@Service
public class ScheduledSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(ScheduledSubscriptionService.class);

    private final OrganizationSubscriptionRepository subscriptionRepository;
    private final SubscriptionPlanRepository planRepository;
    private final BillingHistoryRepository historyRepository;
    private final AuditService auditService;

    public ScheduledSubscriptionService(OrganizationSubscriptionRepository subscriptionRepository,
                                        SubscriptionPlanRepository planRepository,
                                        BillingHistoryRepository historyRepository,
                                        AuditService auditService) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.historyRepository = historyRepository;
        this.auditService = auditService;
    }

    /** Periodic driver. Also callable directly (tests / manual runs). */
    @Scheduled(fixedDelayString = "${bizgrow.billing.scheduled-scan-ms:60000}",
            initialDelayString = "${bizgrow.billing.scheduled-initial-ms:60000}")
    @Transactional
    public void runScheduledSubscriptionChanges() {
        applyDueScheduledChanges(Instant.now());
    }

    @Transactional
    public int applyDueScheduledChanges(Instant now) {
        int applied = 0;

        // 1) Scheduled downgrades due
        for (OrganizationSubscription due : subscriptionRepository.findDueScheduledChanges(now)) {
            OrganizationSubscription sub = subscriptionRepository.findByOrganizationIdForUpdate(due.getOrganizationId()).orElse(null);
            if (sub == null || !sub.hasScheduledChange() || sub.getScheduledChangeAt().isAfter(now)) {
                continue;
            }
            SubscriptionPlan target = sub.getScheduledPlan();
            ScheduledChangeType type = sub.getScheduledChangeType();
            java.util.UUID requestedBy = sub.getScheduledChangeRequestedBy();
            String from = sub.getPlan() != null ? sub.getPlan().getSlug() : "none";

            sub.setPlan(target);
            // clear any paid period; scheduled downgrade takes effect now
            sub.setScheduledPlan(null);
            sub.setScheduledChangeAt(null);
            sub.setScheduledChangeType(null);
            sub.setScheduledChangeRequestedBy(null);
            sub.setCancelAtPeriodEnd(false);
            sub.setCancelledAt(null);
            if (target.getPriceEtb().compareTo(BigDecimal.ZERO) == 0) {
                sub.setCurrentPeriodEnd(null); // Free has no paid period
                sub.setStatus(SubscriptionStatus.ACTIVE);
            } else {
                // lower paid tier for the next period
                sub.setCurrentPeriodStart(now);
                sub.setCurrentPeriodEnd(now.plus(java.time.Duration.ofDays(30)));
                sub.setStatus(SubscriptionStatus.ACTIVE);
            }
            subscriptionRepository.save(sub);

            boolean downgrade = type == ScheduledChangeType.DOWNGRADE_PAID || type == ScheduledChangeType.DOWNGRADE_TO_FREE;
            record(sub, downgrade ? BillingEventType.SUBSCRIPTION_DOWNGRADED : BillingEventType.SUBSCRIPTION_CHANGE_APPLIED,
                    "Scheduled change applied: " + from + " -> " + target.getSlug());
            record(sub, BillingEventType.SUBSCRIPTION_CHANGE_APPLIED, "Scheduled change applied at " + now);
            auditService.record(requestedBy, sub.getOrganizationId(),
                    downgrade ? AuditAction.SUBSCRIPTION_DOWNGRADED : AuditAction.SUBSCRIPTION_CHANGE_APPLIED,
                    "OrganizationSubscription", sub.getId(), Map.of("from", from, "to", target.getSlug()));
            applied++;
        }

        // 2) Cancellations + expirations at period end
        for (OrganizationSubscription exp : subscriptionRepository.findExpiredPeriods(now)) {
            OrganizationSubscription sub = subscriptionRepository.findByOrganizationIdForUpdate(exp.getOrganizationId()).orElse(null);
            if (sub == null || sub.getCurrentPeriodEnd() == null || sub.getCurrentPeriodEnd().isAfter(now)) {
                continue;
            }
            // A scheduled downgrade (handled above) takes precedence; skip those.
            if (sub.hasScheduledChange()) {
                continue;
            }
            if (!sub.isActivePaid() && sub.getStatus() != SubscriptionStatus.PAST_DUE) {
                continue;
            }

            if (sub.isCancelAtPeriodEnd()) {
                // cancelled at period end -> revert to Free
                SubscriptionPlan free = planRepository.findBySlug("free").orElse(null);
                String from = sub.getPlan() != null ? sub.getPlan().getSlug() : "none";
                if (free != null) {
                    sub.setPlan(free);
                }
                sub.setStatus(SubscriptionStatus.CANCELLED);
                sub.setCurrentPeriodEnd(null);
                subscriptionRepository.save(sub);
                record(sub, BillingEventType.SUBSCRIPTION_CANCELLED, "Cancellation applied at period end; reverted to Free");
                auditService.record(null, sub.getOrganizationId(), AuditAction.SUBSCRIPTION_CANCELLED,
                        "OrganizationSubscription", sub.getId(), Map.of("from", from));
            } else {
                // paid period ended without renewal -> EXPIRED (entitlements no longer paid-active)
                sub.setStatus(SubscriptionStatus.EXPIRED);
                subscriptionRepository.save(sub);
                record(sub, BillingEventType.SUBSCRIPTION_EXPIRED, "Paid period ended without verified renewal");
                auditService.record(null, sub.getOrganizationId(), AuditAction.SUBSCRIPTION_EXPIRED,
                        "OrganizationSubscription", sub.getId(), Map.of("plan", sub.getPlan() != null ? sub.getPlan().getSlug() : "none"));
            }
            applied++;
        }

        if (applied > 0) {
            log.info("Applied {} scheduled subscription change(s)", applied);
        }
        return applied;
    }

    private void record(OrganizationSubscription sub, BillingEventType type, String description) {
        BillingHistory h = new BillingHistory();
        h.setOrganizationId(sub.getOrganizationId());
        h.setSubscriptionId(sub.getId());
        h.setEventType(type);
        h.setDescription(description);
        h.setAmountEtb(BigDecimal.ZERO);
        historyRepository.save(h);
    }
}
