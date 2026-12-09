package com.YemomBizGrow.cms.service;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Provider-independent CMS capability registry.
 * Reports supported vs unsupported CMS providers honestly without fake stubs.
 */
@Service
public class CmsProviderRegistry {

    public record CmsProviderStatus(
            String provider,
            boolean supported,
            String status,
            String notes
    ) {
    }

    public List<CmsProviderStatus> listProviders() {
        return List.of(
                new CmsProviderStatus(
                        "WORDPRESS",
                        true,
                        "SUPPORTED",
                        "Official WordPress REST API v2 with Application Passwords, SSRF protection, and encrypted credentials."
                ),
                new CmsProviderStatus(
                        "JOOMLA",
                        false,
                        "UNSUPPORTED",
                        "Joomla Web Services API integration is not yet implemented."
                ),
                new CmsProviderStatus(
                        "SHOPIFY",
                        false,
                        "UNSUPPORTED",
                        "Shopify Admin API integration is not yet implemented."
                )
        );
    }
}
