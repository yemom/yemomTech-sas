package com.YemomBizGrow.cms.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cms_sync_logs")
@Getter
@Setter
@NoArgsConstructor
public class CmsSyncLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "connection_id", nullable = false)
    private UUID connectionId;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "operation", nullable = false, length = 64)
    private CmsSyncOperation operation;

    @Enumerated(EnumType.STRING)
    @Column(name = "resource_type", nullable = false, length = 32)
    private CmsResourceType resourceType;

    @Column(name = "remote_resource_id", length = 128)
    private String remoteResourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private CmsSyncStatus status;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "sanitized_error_message", length = 500)
    private String sanitizedErrorMessage;

    @Column(name = "executed_at", nullable = false, updatable = false)
    private Instant executedAt;

    @Column(name = "executed_by")
    private UUID executedBy;

    @PrePersist
    void onPersist() {
        if (executedAt == null) {
            executedAt = Instant.now();
        }
    }
}
