package com.YemomBizGrow.cms.validation;

import com.YemomBizGrow.cms.config.WordPressProperties;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.seo.crawler.SsrfProtectionService;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * Validates and normalizes WordPress site URLs with SSRF and transport security checks.
 */
@Component
public class WordPressUrlValidator {

    private final WordPressProperties properties;
    private final SsrfProtectionService ssrfProtectionService;

    public WordPressUrlValidator(WordPressProperties properties,
                                 SsrfProtectionService ssrfProtectionService) {
        this.properties = properties;
        this.ssrfProtectionService = ssrfProtectionService;
    }

    public record ValidatedSiteUrl(String normalizedUrl, URI uri, InetAddress resolvedAddress) {
    }

    /**
     * Normalizes a user-supplied WordPress site URL and enforces scheme + SSRF rules.
     */
    public ValidatedSiteUrl validateAndNormalize(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new BadRequestException("WordPress site URL is required.");
        }

        String candidate = rawUrl.trim();
        if (candidate.chars().anyMatch(c -> c <= 0x20)) {
            throw new BadRequestException("WordPress site URL must not contain spaces or control characters.");
        }

        URI uri;
        try {
            uri = new URI(candidate);
        } catch (URISyntaxException e) {
            throw new BadRequestException("WordPress site URL is not a valid URL.");
        }

        String scheme = uri.getScheme() == null ? null : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BadRequestException("Only http:// and https:// WordPress URLs are supported.");
        }
        if (properties.isRequireHttps() && !"https".equals(scheme)) {
            throw new BadRequestException("HTTPS is required for WordPress connections.");
        }
        if (uri.getUserInfo() != null) {
            throw new BadRequestException("WordPress site URL must not contain embedded credentials.");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new BadRequestException("WordPress site URL must not include query parameters or fragments.");
        }

        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("WordPress site URL must include a valid hostname.");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (normalizedHost.endsWith(".")) {
            normalizedHost = normalizedHost.substring(0, normalizedHost.length() - 1);
        }

        int port = uri.getPort();
        boolean defaultPort = port == -1
                || ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);

        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.endsWith("/wp-json")) {
            path = path.substring(0, path.length() - "/wp-json".length());
        } else if (path.endsWith("/wp-admin")) {
            path = path.substring(0, path.length() - "/wp-admin".length());
        }

        StringBuilder normalized = new StringBuilder(scheme)
                .append("://")
                .append(normalizedHost);
        if (!defaultPort) {
            normalized.append(':').append(port);
        }
        if (!path.isEmpty()) {
            normalized.append(path);
        }

        URI normalizedUri = URI.create(normalized.toString());
        InetAddress resolved = resolveAndCheckSsrf(normalizedUri);
        return new ValidatedSiteUrl(normalized.toString(), normalizedUri, resolved);
    }

    public InetAddress resolveAndCheckSsrf(URI uri) {
        if (properties.isAllowLoopbackForTest()) {
            try {
                return InetAddress.getByName(uri.getHost());
            } catch (Exception e) {
                throw new BadRequestException("Host could not be resolved: " + uri.getHost());
            }
        }
        return ssrfProtectionService.validateAndResolve(uri);
    }
}
