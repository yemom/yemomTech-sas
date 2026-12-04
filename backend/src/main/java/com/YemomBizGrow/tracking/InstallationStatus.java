package com.YemomBizGrow.tracking;

/**
 * GTM container installation status.
 * PENDING  → configured but not yet verified on the target site.
 * INSTALLED → script tag found on the site (passive check).
 * VERIFIED → GTM preview/debug confirmed data layer is reachable.
 * FAILED   → last verification attempt failed.
 */
public enum InstallationStatus {
    PENDING,
    INSTALLED,
    VERIFIED,
    FAILED
}
