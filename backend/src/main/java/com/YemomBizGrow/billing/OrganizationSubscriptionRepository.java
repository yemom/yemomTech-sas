package com.YemomBizGrow.billing;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrganizationSubscriptionRepository extends JpaRepository<OrganizationSubscription, UUID> {

    Optional<OrganizationSubscription> findByOrganizationId(UUID organizationId);

    /** Pessimistic write lock to protect against concurrent subscription changes. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM OrganizationSubscription s WHERE s.organizationId = :organizationId")
    Optional<OrganizationSubscription> findByOrganizationIdForUpdate(@Param("organizationId") UUID organizationId);

    /** Scheduled changes whose effective date has arrived. */
    @Query("SELECT s FROM OrganizationSubscription s WHERE s.scheduledPlan IS NOT NULL AND s.scheduledChangeAt IS NOT NULL AND s.scheduledChangeAt <= :now")
    List<OrganizationSubscription> findDueScheduledChanges(@Param("now") Instant now);

    /** Active subscriptions whose paid period has ended (for renewal/expiration processing). */
    @Query("SELECT s FROM OrganizationSubscription s WHERE s.currentPeriodEnd IS NOT NULL AND s.currentPeriodEnd <= :now AND s.status IN (com.YemomBizGrow.billing.SubscriptionStatus.ACTIVE, com.YemomBizGrow.billing.SubscriptionStatus.TRIALING, com.YemomBizGrow.billing.SubscriptionStatus.PAST_DUE)")
    List<OrganizationSubscription> findExpiredPeriods(@Param("now") Instant now);
}
