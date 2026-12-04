package com.YemomBizGrow.cms.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration for the WordPress REST API integration.
 */
@Component
@ConfigurationProperties(prefix = "app.cms.wordpress")
@Getter
@Setter
public class WordPressProperties {

    /** Require HTTPS for WordPress site URLs (enforced true in production). */
    private boolean requireHttps = true;

    /** Allow loopback/private IPs only when explicitly enabled for local test/demo servers. */
    private boolean allowLoopbackForTest = false;

    /** Connection timeout in seconds. */
    private int connectTimeoutSeconds = 10;

    /** Read timeout in seconds. */
    private int readTimeoutSeconds = 20;

    /** Maximum allowed response payload in bytes (default 5 MB). */
    private int maxResponseSizeBytes = 5 * 1024 * 1024;
}
