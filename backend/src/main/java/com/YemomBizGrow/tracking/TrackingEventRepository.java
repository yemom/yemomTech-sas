package com.YemomBizGrow.tracking;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TrackingEventRepository extends JpaRepository<TrackingEvent, UUID> {

    Page<TrackingEvent> findByOrganizationId(UUID organizationId, Pageable pageable);

    Page<TrackingEvent> findByOrganizationIdAndEventType(
            UUID organizationId, TrackingEventType eventType, Pageable pageable);

    Optional<TrackingEvent> findByEventIdAndOrganizationId(String eventId, UUID organizationId);

    Optional<TrackingEvent> findByOrganizationIdAndLeadIdAndEventType(
            UUID organizationId, UUID leadId, TrackingEventType eventType);

    boolean existsByEventIdAndOrganizationId(String eventId, UUID organizationId);

    long countByOrganizationId(UUID organizationId);

    long countByOrganizationIdAndEventType(UUID organizationId, TrackingEventType eventType);

    long countByOrganizationIdAndReceivedAtBetween(
            UUID organizationId, Instant from, Instant to);

    @Query("""
            SELECT e.eventType, COUNT(e) as cnt
            FROM TrackingEvent e
            WHERE e.organizationId = :orgId
              AND e.receivedAt >= :from
            GROUP BY e.eventType
            ORDER BY cnt DESC
            """)
    List<Object[]> countByTypeAfter(@Param("orgId") UUID orgId, @Param("from") Instant from);

    @Query("""
            SELECT e.campaignId, COUNT(e) as cnt
            FROM TrackingEvent e
            WHERE e.organizationId = :orgId
              AND e.campaignId IS NOT NULL
              AND e.receivedAt >= :from
            GROUP BY e.campaignId
            ORDER BY cnt DESC
            """)
    List<Object[]> conversionsByCampaignAfter(@Param("orgId") UUID orgId, @Param("from") Instant from);
}
