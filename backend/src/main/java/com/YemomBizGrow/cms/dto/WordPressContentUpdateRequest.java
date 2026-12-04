package com.YemomBizGrow.cms.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record WordPressContentUpdateRequest(
        @Size(min = 1, max = 500, message = "Title must be between 1 and 500 characters.")
        String title,
        String content,
        @Size(max = 255, message = "Slug must not exceed 255 characters.")
        String slug,
        @Size(max = 2000, message = "Excerpt must not exceed 2000 characters.")
        String excerpt,
        @Pattern(regexp = "^(draft|pending|publish|private)$",
                message = "Status must be draft, pending, publish, or private.")
        String status,
        Long parent,
        @Size(max = 255, message = "Template name is too long.")
        String template,
        List<Long> categories,
        List<Long> tags
) {
}
