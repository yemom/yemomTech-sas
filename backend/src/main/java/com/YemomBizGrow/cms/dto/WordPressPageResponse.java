package com.YemomBizGrow.cms.dto;

public record WordPressPageResponse(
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
        Long parent,
        String template
) {
}
