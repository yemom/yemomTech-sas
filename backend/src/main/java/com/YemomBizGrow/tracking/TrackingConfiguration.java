package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.entity.TimestampedEntity;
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

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * GTM / tracking configuration per organisation-website pair.
 * <p>
 * One row per (organization_id, website_id, provider) — enforced by the
 * unique constraint {@code uq_tracking_org_website} in V21.
 * </p>
 */
@Entity
@Table(name = "tracking_configurations")
@Getter
@Setter
@NoArgsConstructor
public class TrackingConfiguration extends TimestampedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "website_id")
    private UUID websiteId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private TrackingProvider provider = TrackingProvider.GOOGLE_TAG_MANAGER;

    /** GTM Container ID, e.g. {@code GTM-XXXXXXX}. Validated against {@code ^GTM-[A-Z0-9]{4,10}$}. */
    @Column(name = "container_id", nullable = false, length = 50)
    private String containerId;

    /** Optional GTM environment ID (e.g. {@code env-2}). */
    @Column(name = "environment_id", length = 50)
    private String environmentId;

    /** Optional GTM environment auth token. Never exposed in API responses. */
    @Column(name = "auth_token", length = 200)
    private String authToken;

    @Enumerated(EnumType.STRING)
    @Column(name = "installation_status", nullable = false, length = 32)
    private InstallationStatus installationStatus = InstallationStatus.PENDING;

    @Column(name = "consent_required", nullable = false)
    private boolean consentRequired = false;

    /**
     * JSON object describing per-category consent defaults.
     * Example: {@code {"analytics": true, "marketing": false, "functional": true}}
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "consent_configuration", columnDefinition = "jsonb")
    private Map<String, Boolean> consentConfiguration;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "last_validated_at")
    private Instant lastValidatedAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;
}
