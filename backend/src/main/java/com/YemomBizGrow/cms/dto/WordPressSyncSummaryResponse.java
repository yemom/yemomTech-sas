package com.YemomBizGrow.cms.dto;

import com.YemomBizGrow.cms.entity.CmsConnectionStatus;

import java.time.Instant;
import java.util.UUID;

public record WordPressSyncSummaryResponse(
        UUID connectionId,
        CmsConnectionStatus connectionStatus,
        long totalPosts,
        long totalPages,
        Instant syncedAt
) {
}
