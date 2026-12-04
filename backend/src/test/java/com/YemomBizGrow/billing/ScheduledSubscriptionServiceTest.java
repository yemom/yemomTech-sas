package com.YemomBizGrow.billing;

import com.YemomBizGrow.audit.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduledSubscriptionServiceTest {

    @Mock private OrganizationSubscriptionRepository subscriptionRepository;
    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private BillingHistoryRepository historyRepository;
    @Mock private AuditService auditService;

    private ScheduledSubscriptionService service;
    private final UUID orgId = UUID.randomUUID();
    private SubscriptionPlan pro;
    private SubscriptionPlan starter;
    private SubscriptionPlan free;

    @BeforeEach
    void setUp() {
        service = new ScheduledSubscriptionService(subscriptionRepository, planRepository, historyRepository, auditService);
        pro = plan("pro", new BigDecimal("2999"), 2);
        starter = plan("starter", new BigDecimal("999"), 1);
        free = plan("free", BigDecimal.ZERO, 0);
    }

    private static SubscriptionPlan plan(String slug, BigDecimal price, int order) {
        SubscriptionPlan p = new SubscriptionPlan();
        p.setId(UUID.randomUUID());
        p.setSlug(slug);
        p.setName(slug);
        p.setPriceEtb(price);
        p.setSortOrder(order);
        p.setActive(true);
        return p;
    }

    @Test
    @DisplayName("scheduled downgrade to ANOTHER PAID plan does NOT grant an unpaid paid period; requires verified payment")
    void dueScheduledDowngradeApplied() {
        Instant now = Instant.now();
        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setId(UUID.randomUUID());
        sub.setOrganizationId(orgId);
        sub.setPlan(pro);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setScheduledPlan(starter);
        sub.setScheduledChangeAt(now.minusSeconds(1));
        sub.setScheduledChangeType(ScheduledChangeType.DOWNGRADE_PAID);

        when(subscriptionRepository.findDueScheduledChanges(any())).thenReturn(List.of(sub));
        when(subscriptionRepository.findExpiredPeriods(any())).thenReturn(List.of());
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        int applied = service.applyDueScheduledChanges(now);

        assertThat(applied).isEqualTo(1);
        assertThat(sub.getPlan()).isSameAs(pro); // target NOT applied without verified payment
        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.PAST_DUE);
        assertThat(sub.hasScheduledChange()).isFalse();
    }

    @Test
    @DisplayName("scheduled downgrade to Free clears paid period")
    void dueDowngradeToFree() {
        Instant now = Instant.now();
        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setOrganizationId(orgId);
        sub.setPlan(pro);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodEnd(now.minusSeconds(1));
        sub.setScheduledPlan(free);
        sub.setScheduledChangeAt(now.minusSeconds(1));
        sub.setScheduledChangeType(ScheduledChangeType.DOWNGRADE_TO_FREE);

        when(subscriptionRepository.findDueScheduledChanges(any())).thenReturn(List.of(sub));
        when(subscriptionRepository.findExpiredPeriods(any())).thenReturn(List.of());
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.applyDueScheduledChanges(now);

        assertThat(sub.getPlan()).isSameAs(free);
        assertThat(sub.getCurrentPeriodEnd()).isNull();
    }

    @Test
    @DisplayName("cancellation at period end reverts to Free; paid period preserved until end")
    void cancellationAtPeriodEnd() {
        Instant now = Instant.now();
        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setOrganizationId(orgId);
        sub.setPlan(pro);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodEnd(now.minusSeconds(1));
        sub.setCancelAtPeriodEnd(true);

        when(subscriptionRepository.findDueScheduledChanges(any())).thenReturn(List.of());
        when(subscriptionRepository.findExpiredPeriods(any())).thenReturn(List.of(sub));
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(planRepository.findBySlug("free")).thenReturn(Optional.of(free));

        service.applyDueScheduledChanges(now);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(sub.getPlan()).isSameAs(free);
    }

    @Test
    @DisplayName("paid period ended without verified renewal -> EXPIRED (not silently active)")
    void expirationWithoutRenewal() {
        Instant now = Instant.now();
        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setOrganizationId(orgId);
        sub.setPlan(pro);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodEnd(now.minusSeconds(1));
        sub.setCancelAtPeriodEnd(false);

        when(subscriptionRepository.findDueScheduledChanges(any())).thenReturn(List.of());
        when(subscriptionRepository.findExpiredPeriods(any())).thenReturn(List.of(sub));
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        service.applyDueScheduledChanges(now);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    @DisplayName("not-yet-due scheduled change is not applied")
    void notYetDueNotApplied() {
        Instant now = Instant.now();
        OrganizationSubscription sub = new OrganizationSubscription();
        sub.setOrganizationId(orgId);
        sub.setScheduledPlan(starter);
        sub.setScheduledChangeAt(now.plus(1, ChronoUnit.DAYS));
        sub.setScheduledChangeType(ScheduledChangeType.DOWNGRADE_PAID);
        sub.setPlan(pro);
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setCurrentPeriodEnd(now.plus(1, ChronoUnit.DAYS));

        when(subscriptionRepository.findDueScheduledChanges(any())).thenReturn(List.of());
        when(subscriptionRepository.findExpiredPeriods(any())).thenReturn(List.of());

        assertThat(service.applyDueScheduledChanges(now)).isEqualTo(0);
        assertThat(sub.hasScheduledChange()).isTrue();
        assertThat(sub.getPlan()).isSameAs(pro);
    }
}
