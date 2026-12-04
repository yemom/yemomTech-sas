package com.YemomBizGrow.tracking.dto;

import com.YemomBizGrow.tracking.InstallationStatus;
import com.YemomBizGrow.tracking.TrackingConfiguration;
import com.YemomBizGrow.tracking.TrackingProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class TrackingConfigurationDto {

    private TrackingConfigurationDto() {
    }

    public record UpsertRequest(
            UUID websiteId,

            @NotBlank(message = "GTM container ID is required")
            @Size(max = 50, message = "Container ID must not exceed 50 characters")
            String containerId,

            @Size(max = 50, message = "Environment ID must not exceed 50 characters")
            String environmentId,

            @Size(max = 200, message = "Auth token must not exceed 200 characters")
            String authToken,

            Boolean consentRequired,
            Map<String, Boolean> consentConfiguration,
            Boolean enabled
    ) {
    }

    public record ConfigResponse(
            UUID id,
            UUID organizationId,
            UUID websiteId,
            String websiteName,
            String websiteDomain,
            TrackingProvider provider,
            String containerId,
            String environmentId,
            boolean hasAuthToken,
            InstallationStatus installationStatus,
            boolean consentRequired,
            Map<String, Boolean> consentConfiguration,
            boolean enabled,
            Instant lastValidatedAt,
            Instant createdAt,
            Instant updatedAt
    ) {
        public static ConfigResponse from(TrackingConfiguration config, String websiteName, String websiteDomain) {
            return new ConfigResponse(
                    config.getId(),
                    config.getOrganizationId(),
                    config.getWebsiteId(),
                    websiteName,
                    websiteDomain,
                    config.getProvider(),
                    config.getContainerId(),
                    config.getEnvironmentId(),
                    config.getAuthToken() != null && !config.getAuthToken().isBlank(),
                    config.getInstallationStatus(),
                    config.isConsentRequired(),
                    config.getConsentConfiguration(),
                    config.isEnabled(),
                    config.getLastValidatedAt(),
                    config.getCreatedAt(),
                    config.getUpdatedAt()
            );
        }
    }

    public record SnippetResponse(
            UUID configurationId,
            String containerId,
            String environmentId,
            boolean consentRequired,
            Map<String, Boolean> consentConfiguration,
            String headSnippet,
            String bodySnippet,
            String dataLayerInitSnippet
    ) {
    }

    public record VerifyResponse(
            UUID configurationId,
            InstallationStatus installationStatus,
            boolean containerIdDetected,
            boolean dataLayerDetected,
            String checkedUrl,
            String message,
            Instant verifiedAt
    ) {
    }
}
