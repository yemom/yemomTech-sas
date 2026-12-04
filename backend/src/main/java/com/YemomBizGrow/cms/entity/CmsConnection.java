package com.YemomBizGrow.cms.entity;

import com.YemomBizGrow.common.entity.TimestampedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cms_connections",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_cms_connections_org_provider_url",
                columnNames = {"organization_id", "provider", "site_url"}))
@Getter
@Setter
@NoArgsConstructor
public class CmsConnection extends TimestampedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "website_id")
    private UUID websiteId;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 32)
    private CmsProvider provider = CmsProvider.WORDPRESS;

    @Column(name = "site_url", nullable = false, length = 2048)
    private String siteUrl;

    @Column(name = "site_name", nullable = false, length = 255)
    private String siteName;

    @Column(name = "username", nullable = false, length = 255)
    private String username;

    /** AES-256-GCM encrypted Application Password. Never exposed in DTOs or logs. */
    @Column(name = "encrypted_credential", nullable = false, columnDefinition = "TEXT")
    private String encryptedCredential;

    @Enumerated(EnumType.STRING)
    @Column(name = "connection_status", nullable = false, length = 32)
    private CmsConnectionStatus connectionStatus = CmsConnectionStatus.CONNECTED;

    @Column(name = "remote_user_id")
    private Long remoteUserId;

    @Column(name = "remote_user_name", length = 255)
    private String remoteUserName;

    @Column(name = "last_error_code", length = 64)
    private String lastErrorCode;

    @Column(name = "last_error_message", length = 500)
    private String lastErrorMessage;

    @Column(name = "last_validated_at")
    private Instant lastValidatedAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "created_by")
    private UUID createdBy;

    @Column(name = "updated_by")
    private UUID updatedBy;
}
