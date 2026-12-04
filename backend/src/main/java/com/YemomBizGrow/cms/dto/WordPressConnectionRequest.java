package com.YemomBizGrow.cms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record WordPressConnectionRequest(
        UUID websiteId,
        @NotBlank(message = "WordPress site URL is required.")
        @Size(max = 2048, message = "WordPress site URL is too long.")
        String siteUrl,
        @NotBlank(message = "WordPress username is required.")
        @Size(max = 255, message = "WordPress username is too long.")
        String username,
        @NotBlank(message = "WordPress Application Password is required.")
        @Size(max = 512, message = "WordPress Application Password is too long.")
        String applicationPassword
) {
}
