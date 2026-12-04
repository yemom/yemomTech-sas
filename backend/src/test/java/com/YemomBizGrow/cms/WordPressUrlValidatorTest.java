package com.YemomBizGrow.cms;

import com.YemomBizGrow.cms.config.WordPressProperties;
import com.YemomBizGrow.cms.validation.WordPressUrlValidator;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.seo.crawler.SsrfProtectionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WordPressUrlValidatorTest {

    private WordPressProperties properties;
    private WordPressUrlValidator validator;

    @BeforeEach
    void setUp() {
        properties = new WordPressProperties();
        properties.setRequireHttps(true);
        properties.setAllowLoopbackForTest(false);
        validator = new WordPressUrlValidator(properties, new SsrfProtectionService());
    }

    @Test
    @DisplayName("normalizes trailing slash, /wp-json, and /wp-admin")
    void normalizesSiteUrls() {
        properties.setAllowLoopbackForTest(true);
        assertThat(validator.validateAndNormalize("https://Example.COM/").normalizedUrl())
                .isEqualTo("https://example.com");
        assertThat(validator.validateAndNormalize("https://example.com/blog/wp-json/").normalizedUrl())
                .isEqualTo("https://example.com/blog");
        assertThat(validator.validateAndNormalize("https://example.com/wp-admin").normalizedUrl())
                .isEqualTo("https://example.com");
    }

    @Test
    @DisplayName("rejects HTTP when requireHttps is enabled")
    void rejectsHttpWhenHttpsRequired() {
        assertThatThrownBy(() -> validator.validateAndNormalize("http://example.com"))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("HTTPS is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://localhost",
            "https://127.0.0.1",
            "https://[::1]",
            "https://10.0.0.1",
            "https://172.16.0.5",
            "https://192.168.1.10",
            "https://169.254.169.254/latest/meta-data",
            "https://metadata.google.internal",
            "https://admin.internal",
            "https://user:pass@example.com",
            "https://example.com?foo=bar",
            "https://example.com#section",
            "file:///etc/passwd",
            "ftp://example.com"
    })
    @DisplayName("blocks SSRF, credentials-in-URL, query params, and prohibited schemes")
    void blocksUnsafeUrls(String unsafeUrl) {
        assertThatThrownBy(() -> validator.validateAndNormalize(unsafeUrl))
                .isInstanceOf(BadRequestException.class);
    }
}
