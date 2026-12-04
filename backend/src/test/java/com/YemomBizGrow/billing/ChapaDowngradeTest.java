package com.YemomBizGrow.billing;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.billing.dto.InitializePaymentRequest;
import com.YemomBizGrow.billing.dto.InitializePaymentResponse;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.membership.AccessControlService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * §2 Chapa subscription downgrade correctness: an active paid subscription can
 * never be silently downgraded at payment initialization; downgrades are
 * scheduled at period end; paid entitlements are preserved; scheduled changes
 * are cancellable; concurrency + replay safe.
 */
@ExtendWith(MockitoExtension.class)
class ChapaDowngradeTest {

    @Mock private SubscriptionPlanRepository planRepository;
    @Mock private OrganizationSubscriptionRepository subscriptionRepository;
    @Mock private PaymentTransactionRepository transactionRepository;
    @Mock private BillingHistoryRepository historyRepository;
    @Mock private AccessControlService accessControlService;
    @Mock private AuditService auditService;
    @Mock private ChapaClient chapaClient;

    private BillingService billingService;

    private final UUID orgId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    private SubscriptionPlan free;      // sortOrder 0, 0 ETB
    private SubscriptionPlan starter;   // sortOrder 1, paid
    private SubscriptionPlan pro;       // sortOrder 2, paid (higher tier)
    private OrganizationSubscription activePaidPro;

    @BeforeEach
    void setUp() {
        billingService = new BillingService(planRepository, subscriptionRepository, transactionRepository,
                historyRepository, accessControlService, auditService, chapaClient, new ObjectMapper());

        free = plan("free", "Free", BigDecimal.ZERO, 0);
        starter = plan("starter", "Starter", new BigDecimal("999.00"), 1);
        pro = plan("pro", "Pro", new BigDecimal("2999.00"), 2);

        activePaidPro = new OrganizationSubscription();
        activePaidPro.setId(UUID.randomUUID());
        activePaidPro.setOrganizationId(orgId);
        activePaidPro.setPlan(pro);
        activePaidPro.setStatus(SubscriptionStatus.ACTIVE);
        activePaidPro.setCurrentPeriodStart(Instant.now().minus(10, ChronoUnit.DAYS));
        activePaidPro.setCurrentPeriodEnd(Instant.now().plus(20, ChronoUnit.DAYS));
    }

    private static SubscriptionPlan plan(String slug, String name, BigDecimal price, int order) {
        SubscriptionPlan p = new SubscriptionPlan();
        p.setId(UUID.randomUUID());
        p.setSlug(slug);
        p.setName(name);
        p.setPriceEtb(price);
        p.setSortOrder(order);
        p.setActive(true);
        return p;
    }

    private void stubActivePaidPro() {
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(activePaidPro));
        when(subscriptionRepository.save(any(OrganizationSubscription.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    /* ---------- Active paid -> Free: NOT silent immediate downgrade ---------- */
    @Test
    @DisplayName("active paid subscription attempting Free downgrade is SCHEDULED, not silently downgraded; no payment")
    void activePaidToFreeSchedules() {
        when(planRepository.findBySlug("free")).thenReturn(Optional.of(free));
        stubActivePaidPro();

        InitializePaymentResponse resp = billingService.initializePayment(orgId,
                new InitializePaymentRequest("free", null), userId, "u@biz.et");

        assertThat(resp.txRef()).isEqualTo("scheduled_downgrade");
        assertThat(activePaidPro.getPlan()).isSameAs(pro);                 // entitlements preserved
        assertThat(activePaidPro.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(activePaidPro.getScheduledPlan()).isSameAs(free);
        assertThat(activePaidPro.getScheduledChangeType()).isEqualTo(ScheduledChangeType.DOWNGRADE_TO_FREE);
        assertThat(activePaidPro.getScheduledChangeAt()).isEqualTo(activePaidPro.getCurrentPeriodEnd());
        verify(chapaClient, never()).initialize(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
        verify(auditService).record(eq(userId), eq(orgId), eq(AuditAction.SUBSCRIPTION_DOWNGRADE_SCHEDULED), any(), any(), any());
    }

    /* ---------- Active paid -> lower paid tier: scheduled, not silent ---------- */
    @Test
    @DisplayName("active paid subscription attempting lower-tier downgrade is SCHEDULED; paid entitlements preserved; no payment")
    void activePaidToLowerPaidSchedules() {
        when(planRepository.findBySlug("starter")).thenReturn(Optional.of(starter));
        stubActivePaidPro();

        InitializePaymentResponse resp = billingService.initializePayment(orgId,
                new InitializePaymentRequest("starter", null), userId, "u@biz.et");

        assertThat(resp.txRef()).isEqualTo("scheduled_downgrade");
        assertThat(activePaidPro.getPlan()).isSameAs(pro);
        assertThat(activePaidPro.getScheduledPlan()).isSameAs(starter);
        assertThat(activePaidPro.getScheduledChangeType()).isEqualTo(ScheduledChangeType.DOWNGRADE_PAID);
        verify(chapaClient, never()).initialize(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    /* ---------- Upgrade: allowed via verified payment; never instant downgrade ---------- */
    @Test
    @DisplayName("upgrade from lower paid tier proceeds to verified payment; not a silent downgrade; no scheduling")
    void upgradeProceedsToPayment() {
        OrganizationSubscription activePaidStarter = activePaidPro;
        activePaidStarter.setPlan(starter);
        when(planRepository.findBySlug("pro")).thenReturn(Optional.of(pro));
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(activePaidStarter));
        when(transactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(chapaClient.initialize(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new ChapaClient.ChapaInitializeResult(true, "https://checkout/x", "bg_1", "ok"));

        InitializePaymentResponse resp = billingService.initializePayment(orgId,
                new InitializePaymentRequest("pro", null), userId, "u@biz.et");

        assertThat(resp.checkoutUrl()).isEqualTo("https://checkout/x");
        assertThat(activePaidStarter.getScheduledPlan()).isNull();
        assertThat(activePaidStarter.getPlan()).isSameAs(starter); // not changed until verified payment
        verify(chapaClient).initialize(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    /* ---------- Reject invalid plan transitions ---------- */
    @Test
    @DisplayName("unknown plan rejected; inactive plan rejected")
    void invalidPlanRejected() {
        when(planRepository.findBySlug("nope")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> billingService.initializePayment(orgId, new InitializePaymentRequest("nope", null), userId, "u@biz.et"))
                .isInstanceOf(com.YemomBizGrow.common.exception.NotFoundException.class);

        SubscriptionPlan inactive = plan("legacy", "Legacy", new BigDecimal("1.00"), 9);
        inactive.setActive(false);
        when(planRepository.findBySlug("legacy")).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> billingService.initializePayment(orgId, new InitializePaymentRequest("legacy", null), userId, "u@biz.et"))
                .isInstanceOf(BadRequestException.class);
    }

    /* ---------- Scheduled downgrade cancellation ---------- */
    @Test
    @DisplayName("scheduled downgrade can be cancelled before effective date; paid entitlements unchanged")
    void cancelScheduledDowngrade() {
        activePaidPro.setScheduledPlan(starter);
        activePaidPro.setScheduledChangeAt(Instant.now().plus(1, ChronoUnit.DAYS));
        activePaidPro.setScheduledChangeType(ScheduledChangeType.DOWNGRADE_PAID);
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(activePaidPro));
        when(subscriptionRepository.save(any(OrganizationSubscription.class))).thenAnswer(inv -> inv.getArgument(0));

        billingService.cancelScheduledDowngrade(orgId, userId);

        assertThat(activePaidPro.hasScheduledChange()).isFalse();
        assertThat(activePaidPro.getPlan()).isSameAs(pro);
        verify(auditService).record(eq(userId), eq(orgId), eq(AuditAction.SUBSCRIPTION_DOWNGRADE_CANCELLED), any(), any(), any());
    }

    @Test
    @DisplayName("cancelling when nothing is scheduled is rejected")
    void cancelWhenNoneScheduledRejected() {
        when(subscriptionRepository.findByOrganizationIdForUpdate(orgId)).thenReturn(Optional.of(activePaidPro));
        assertThatThrownBy(() -> billingService.cancelScheduledDowngrade(orgId, userId)).isInstanceOf(BadRequestException.class);
    }

    /* ---------- Frontend cannot manipulate subscription status ---------- */
    @Test
    @DisplayName("payment initialization requires ORG_UPDATE permission")
    void requiresPermission() {
        org.mockito.Mockito.doThrow(new com.YemomBizGrow.common.exception.ForbiddenException("nope"))
                .when(accessControlService).requirePermission(userId, orgId, com.YemomBizGrow.membership.Permission.ORG_UPDATE);
        assertThatThrownBy(() -> billingService.initializePayment(orgId, new InitializePaymentRequest("starter", null), userId, "u@biz.et"))
                .isInstanceOf(com.YemomBizGrow.common.exception.ForbiddenException.class);
        verify(chapaClient, never()).initialize(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }
}
