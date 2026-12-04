package com.YemomBizGrow.tracking;

import com.YemomBizGrow.common.exception.BadRequestException;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validates Google Tag Manager container IDs, environment IDs, and prevents
 * script/HTML injection into generated GTM snippets.
 */
public final class GtmIdValidator {

    private static final Pattern GTM_CONTAINER_PATTERN = Pattern.compile("^GTM-[A-Z0-9]{4,10}$");
    private static final Pattern GTM_ENV_PATTERN = Pattern.compile("^env-[0-9]{1,6}$");
    private static final Pattern GTM_AUTH_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,120}$");

    private GtmIdValidator() {
    }

    public static String normalizeAndValidateContainerId(String rawContainerId) {
        if (rawContainerId == null || rawContainerId.isBlank()) {
            throw new BadRequestException("GTM container ID is required.");
        }
        String normalized = rawContainerId.trim().toUpperCase(Locale.ROOT);
        if (!GTM_CONTAINER_PATTERN.matcher(normalized).matches()) {
            throw new BadRequestException(
                    "Invalid GTM container ID. Expected format GTM-XXXXXXX (4 to 10 alphanumeric characters).");
        }
        return normalized;
    }

    public static String validateEnvironmentId(String rawEnvironmentId) {
        if (rawEnvironmentId == null || rawEnvironmentId.isBlank()) {
            return null;
        }
        String trimmed = rawEnvironmentId.trim();
        if (!GTM_ENV_PATTERN.matcher(trimmed).matches()) {
            throw new BadRequestException(
                    "Invalid GTM environment ID. Expected format env-N (e.g. env-2).");
        }
        return trimmed;
    }

    public static String validateAuthToken(String rawAuthToken) {
        if (rawAuthToken == null || rawAuthToken.isBlank()) {
            return null;
        }
        String trimmed = rawAuthToken.trim();
        if (!GTM_AUTH_PATTERN.matcher(trimmed).matches()) {
            throw new BadRequestException(
                    "Invalid GTM environment auth token format.");
        }
        return trimmed;
    }
}
