package com.YemomBizGrow.cms.dto;

import java.util.List;

public record WordPressContentPageResponse<T>(
        List<T> items,
        int page,
        int perPage,
        long totalItems,
        int totalPages
) {
}
