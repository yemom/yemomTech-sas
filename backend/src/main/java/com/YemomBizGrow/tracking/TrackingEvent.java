package com.YemomBizGrow.tracking;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A single conversion or interaction event received from the browser or server.
 * <p>
 * Deduplication: the DB enforces {@code UNIQUE(event_id, organization_id)}.
 * Duplicate inserts are caught and silently ignored (HTTP 200 / no-op).
 * </p>
 * <p>
 * PII policy: raw IP addresses are NEVER stored. {@code ipHash} holds a
 * SHA-256 hex digest only.  User-agent is stored verbatim for bot-detection;
 * it does not constitute PII under GDPR/PDPA.  No passwords, tokens, card
 * numbers, or full phone numbers are allowed in {@code metadata}.
 * </p>
 */
@Entity
@Table(name = "tracking_events")
@Getter
@Setter
@NoArgsConstructor
public class TrackingEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Client-supplied deduplication key. Must be unique per organization. */
    @Column(name = "event_id", nullable = false, length = 128)
    private String eventId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "website_id")
    private UUID websiteId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 64)
    private TrackingEventType eventType;

    @Column(name = "event_name", length = 150)
    private String eventName;

    // UTM Attribution
    @Column(name = "utm_source", length = 200)
    private String utmSource;

    @Column(name = "utm_medium", length = 200)
    private String utmMedium;

    @Column(name = "utm_campaign", length = 200)
    private String utmCampaign;

    @Column(name = "utm_term", length = 200)
    private String utmTerm;

    @Column(name = "utm_content", length = 200)
    private String utmContent;

    @Column(name = "referrer", columnDefinition = "TEXT")
    private String referrer;

    @Column(name = "landing_page", columnDefinition = "TEXT")
    private String landingPage;

    @Column(name = "value_etb", precision = 15, scale = 2)
    private BigDecimal valueEtb;

    @Column(name = "currency", length = 10)
    private String currency = "ETB";

    @Column(name = "lead_id")
    private UUID leadId;

    @Column(name = "campaign_id")
    private UUID campaignId;

    @Column(name = "client_id", length = 255)
    private String clientId;

    @Column(name = "session_id", length = 255)
    private String sessionId;

    @Column(name = "user_agent", columnDefinition = "TEXT")
    private String userAgent;

    /** SHA-256 hex of the visitor's IP. Never the raw IP. */
    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata", columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt = Instant.now();
}
