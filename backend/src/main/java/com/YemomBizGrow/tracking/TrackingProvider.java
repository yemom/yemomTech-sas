package com.YemomBizGrow.tracking;

/**
 * Tracking providers supported by the platform.
 * Only GOOGLE_TAG_MANAGER is implemented in V21; additional providers
 * (SEGMENT, MATOMO) may be added later without a schema migration.
 */
public enum TrackingProvider {
    GOOGLE_TAG_MANAGER
}
