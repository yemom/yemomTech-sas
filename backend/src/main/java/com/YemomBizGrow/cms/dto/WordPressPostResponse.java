package com.YemomBizGrow.cms.dto;

import java.util.List;

public record WordPressPostResponse(
        Long id,
        String date,
        String modified,
        String slug,
        String status,
        String link,
        String previewUrl,
        String titleRaw,
        String titleRendered,
        String contentRaw,
        String contentRendered,
        String excerptRaw,
        String excerptRendered,
        boolean rawEditable,
        Long author,
        Long featuredMedia,
        List<Long> categories,
        List<Long> tags
) {
}
