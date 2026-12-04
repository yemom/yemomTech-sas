package com.YemomBizGrow.tracking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Maintains first-touch and last-touch UTM attribution for an anonymous visitor
 * identified by {@code clientId} within a given organisation.
 */
@Entity
@Table(name = "visitor_attributions")
@Getter
@Setter
@NoArgsConstructor
public class VisitorAttribution {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "client_id", nullable = false, length = 255)
    private String clientId;

    // First-touch
    @Column(name = "first_utm_source", length = 200) private String firstUtmSource;
    @Column(name = "first_utm_medium", length = 200) private String firstUtmMedium;
    @Column(name = "first_utm_campaign", length = 200) private String firstUtmCampaign;
    @Column(name = "first_utm_term", length = 200) private String firstUtmTerm;
    @Column(name = "first_utm_content", length = 200) private String firstUtmContent;
    @Column(name = "first_referrer", columnDefinition = "TEXT") private String firstReferrer;
    @Column(name = "first_landing_page", columnDefinition = "TEXT") private String firstLandingPage;
    @Column(name = "first_seen_at", nullable = false) private Instant firstSeenAt = Instant.now();

    // Last-touch
    @Column(name = "last_utm_source", length = 200) private String lastUtmSource;
    @Column(name = "last_utm_medium", length = 200) private String lastUtmMedium;
    @Column(name = "last_utm_campaign", length = 200) private String lastUtmCampaign;
    @Column(name = "last_utm_term", length = 200) private String lastUtmTerm;
    @Column(name = "last_utm_content", length = 200) private String lastUtmContent;
    @Column(name = "last_referrer", columnDefinition = "TEXT") private String lastReferrer;
    @Column(name = "last_landing_page", columnDefinition = "TEXT") private String lastLandingPage;
    @Column(name = "last_seen_at", nullable = false) private Instant lastSeenAt = Instant.now();

    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false) private Instant updatedAt = Instant.now();
}
