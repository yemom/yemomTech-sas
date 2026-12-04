package com.YemomBizGrow.cms.dto;

import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncLog;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.entity.CmsSyncStatus;

import java.time.Instant;
import java.util.UUID;

public record CmsSyncLogResponse(
        UUID id,
        UUID connectionId,
        CmsSyncOperation operation,
        CmsResourceType resourceType,
        String remoteResourceId,
        CmsSyncStatus status,
        String errorCode,
        String sanitizedErrorMessage,
        Instant executedAt,
        UUID executedBy
) {
    public static CmsSyncLogResponse from(CmsSyncLog log) {
        return new CmsSyncLogResponse(
                log.getId(),
                log.getConnectionId(),
                log.getOperation(),
                log.getResourceType(),
                log.getRemoteResourceId(),
                log.getStatus(),
                log.getErrorCode(),
                log.getSanitizedErrorMessage(),
                log.getExecutedAt(),
                log.getExecutedBy()
        );
    }
}
