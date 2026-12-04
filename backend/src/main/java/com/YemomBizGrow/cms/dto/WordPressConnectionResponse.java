package com.YemomBizGrow.cms.dto;

import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsConnectionStatus;
import com.YemomBizGrow.cms.entity.CmsProvider;

import java.time.Instant;
import java.util.UUID;

public record WordPressConnectionResponse(
        UUID id,
        UUID organizationId,
        UUID websiteId,
        CmsProvider provider,
        String siteUrl,
        String siteName,
        String username,
        CmsConnectionStatus connectionStatus,
        Long remoteUserId,
        String remoteUserName,
        String lastErrorCode,
        String lastErrorMessage,
        Instant lastValidatedAt,
        Instant lastSyncedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static WordPressConnectionResponse from(CmsConnection entity) {
        return new WordPressConnectionResponse(
                entity.getId(),
                entity.getOrganizationId(),
                entity.getWebsiteId(),
                entity.getProvider(),
                entity.getSiteUrl(),
                entity.getSiteName(),
                entity.getUsername(),
                entity.getConnectionStatus(),
                entity.getRemoteUserId(),
                entity.getRemoteUserName(),
                entity.getLastErrorCode(),
                entity.getLastErrorMessage(),
                entity.getLastValidatedAt(),
                entity.getLastSyncedAt(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
