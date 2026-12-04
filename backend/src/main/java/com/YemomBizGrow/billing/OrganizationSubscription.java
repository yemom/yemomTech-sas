package com.YemomBizGrow.billing;

import com.YemomBizGrow.common.entity.TimestampedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "organization_subscriptions")
@Getter
@Setter
@NoArgsConstructor
public class OrganizationSubscription extends TimestampedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "plan_id", nullable = false)
    private SubscriptionPlan plan;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SubscriptionStatus status = SubscriptionStatus.ACTIVE;

    @Column(name = "current_period_start", nullable = false)
    private Instant currentPeriodStart = Instant.now();

    @Column(name = "current_period_end")
    private Instant currentPeriodEnd;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_at_period_end", nullable = false)
    private boolean cancelAtPeriodEnd = false;

    @Column(name = "chapa_subscription_id")
    private String chapaSubscriptionId;

    /* ---------- scheduled plan change (e.g. downgrade at period end) ---------- */

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "scheduled_plan_id", nullable = true)
    private SubscriptionPlan scheduledPlan;

    @Column(name = "scheduled_change_at")
    private Instant scheduledChangeAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "scheduled_change_type", length = 40)
    private ScheduledChangeType scheduledChangeType;

    @Column(name = "scheduled_change_requested_by")
    private java.util.UUID scheduledChangeRequestedBy;

    /** Optimistic locking to protect concurrent subscription changes. */
    @jakarta.persistence.Version
    @Column(name = "version", nullable = false)
    private long version = 0L;

    /** True while a paid plan is active and paid entitlements must be preserved. */
    public boolean isActivePaid() {
        return (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.TRIALING)
                && plan != null
                && plan.getPriceEtb() != null
                && plan.getPriceEtb().signum() > 0;
    }

    public boolean hasScheduledChange() {
        return scheduledPlan != null && scheduledChangeAt != null && scheduledChangeType != null;
    }
}
