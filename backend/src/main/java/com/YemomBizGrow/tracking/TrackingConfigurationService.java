package com.YemomBizGrow.tracking;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.integration.google.EncryptionService;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.seo.crawler.SafeFetchResult;
import com.YemomBizGrow.seo.crawler.SafeHttpClient;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.ConfigResponse;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.SnippetResponse;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.UpsertRequest;
import com.YemomBizGrow.tracking.dto.TrackingConfigurationDto.VerifyResponse;
import com.YemomBizGrow.website.Website;
import com.YemomBizGrow.website.WebsiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class TrackingConfigurationService {

    private static final Logger log = LoggerFactory.getLogger(TrackingConfigurationService.class);

    private final TrackingConfigurationRepository configRepository;
    private final WebsiteRepository websiteRepository;
    private final AccessControlService accessControlService;
    private final AuditService auditService;
    private final EncryptionService encryptionService;
    private final SafeHttpClient safeHttpClient;

    public TrackingConfigurationService(
            TrackingConfigurationRepository configRepository,
            WebsiteRepository websiteRepository,
            AccessControlService accessControlService,
            AuditService auditService,
            EncryptionService encryptionService,
            SafeHttpClient safeHttpClient
    ) {
        this.configRepository = configRepository;
        this.websiteRepository = websiteRepository;
        this.accessControlService = accessControlService;
        this.auditService = auditService;
        this.encryptionService = encryptionService;
        this.safeHttpClient = safeHttpClient;
    }

    @Transactional(readOnly = true)
    public PageResponse<ConfigResponse> list(UUID actorUserId, UUID organizationId, Pageable pageable) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_VIEW);
        Page<TrackingConfiguration> page = configRepository.findByOrganizationId(organizationId, pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    @Transactional(readOnly = true)
    public ConfigResponse get(UUID actorUserId, UUID organizationId, UUID configId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_VIEW);
        TrackingConfiguration config = configRepository.findByIdAndOrganizationId(configId, organizationId)
                .orElseThrow(() -> new NotFoundException("Tracking configuration not found."));
        return toResponse(config);
    }

    @Transactional
    public ConfigResponse upsert(UUID actorUserId, UUID organizationId, UpsertRequest request) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_MANAGE);

        String containerId = GtmIdValidator.normalizeAndValidateContainerId(request.containerId());
        String envId = GtmIdValidator.validateEnvironmentId(request.environmentId());
        String authToken = GtmIdValidator.validateAuthToken(request.authToken());

        if (request.websiteId() != null) {
            websiteRepository.findByIdAndOrganizationId(request.websiteId(), organizationId)
                    .orElseThrow(() -> new NotFoundException("Website not found in this organization."));
        }

        TrackingConfiguration config = configRepository
                .findByOrganizationIdAndWebsiteIdAndProvider(
                        organizationId, request.websiteId(), TrackingProvider.GOOGLE_TAG_MANAGER)
                .orElse(null);

        boolean isNew = (config == null);
        if (isNew) {
            config = new TrackingConfiguration();
            config.setOrganizationId(organizationId);
            config.setWebsiteId(request.websiteId());
            config.setProvider(TrackingProvider.GOOGLE_TAG_MANAGER);
            config.setCreatedBy(actorUserId);
            config.setInstallationStatus(InstallationStatus.PENDING);
        } else if (!containerId.equals(config.getContainerId())) {
            config.setInstallationStatus(InstallationStatus.PENDING);
            config.setLastValidatedAt(null);
        }

        config.setContainerId(containerId);
        config.setEnvironmentId(envId);
        if (authToken != null) {
            config.setAuthToken(encryptionService.encrypt(authToken));
        }
        if (request.consentRequired() != null) {
            config.setConsentRequired(request.consentRequired());
        }
        if (request.consentConfiguration() != null) {
            config.setConsentConfiguration(sanitizeConsentMap(request.consentConfiguration()));
        }
        if (request.enabled() != null) {
            config.setEnabled(request.enabled());
        }

        TrackingConfiguration saved = configRepository.save(config);

        auditService.record(
                actorUserId,
                organizationId,
                isNew ? AuditAction.TRACKING_CONFIG_CREATED : AuditAction.TRACKING_CONFIG_UPDATED,
                "TrackingConfiguration",
                saved.getId(),
                Map.of("containerId", saved.getContainerId(), "provider", saved.getProvider().name())
        );

        log.info("Tracking configuration {} ({}) for org {}", isNew ? "created" : "updated", saved.getContainerId(), organizationId);
        return toResponse(saved);
    }

    @Transactional
    public void delete(UUID actorUserId, UUID organizationId, UUID configId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_MANAGE);
        TrackingConfiguration config = configRepository.findByIdAndOrganizationId(configId, organizationId)
                .orElseThrow(() -> new NotFoundException("Tracking configuration not found."));
        configRepository.delete(config);
        auditService.record(
                actorUserId,
                organizationId,
                AuditAction.TRACKING_CONFIG_DELETED,
                "TrackingConfiguration",
                configId,
                Map.of("containerId", config.getContainerId())
        );
    }

    @Transactional(readOnly = true)
    public SnippetResponse getSnippets(UUID actorUserId, UUID organizationId, UUID configId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_VIEW);
        TrackingConfiguration config = configRepository.findByIdAndOrganizationId(configId, organizationId)
                .orElseThrow(() -> new NotFoundException("Tracking configuration not found."));

        String containerId = config.getContainerId();
        String envQuery = buildEnvQuery(config);
        String consentScript = buildConsentInitSnippet(config);

        String dataLayerInit = consentScript + "window.dataLayer = window.dataLayer || [];";

        String headSnippet = """
                <!-- Google Tag Manager -->
                <script>%s
                (function(w,d,s,l,i){w[l]=w[l]||[];w[l].push({'gtm.start':
                new Date().getTime(),event:'gtm.js'});var f=d.getElementsByTagName(s)[0],
                j=d.createElement(s),dl=l!='dataLayer'?'&l='+l:'';j.async=true;j.src=
                'https://www.googletagmanager.com/gtm.js?id='+i+dl+'%s';f.parentNode.insertBefore(j,f);
                })(window,document,'script','dataLayer','%s');</script>
                <!-- End Google Tag Manager -->""".formatted(
                consentScript.isEmpty() ? "" : "\n" + consentScript,
                envQuery,
                containerId
        );

        String bodySnippet = """
                <!-- Google Tag Manager (noscript) -->
                <noscript><iframe src="https://www.googletagmanager.com/ns.html?id=%s%s"
                height="0" width="0" style="display:none;visibility:hidden"></iframe></noscript>
                <!-- End Google Tag Manager (noscript) -->""".formatted(containerId, envQuery);

        return new SnippetResponse(
                config.getId(),
                containerId,
                config.getEnvironmentId(),
                config.isConsentRequired(),
                config.getConsentConfiguration(),
                headSnippet,
                bodySnippet,
                dataLayerInit
        );
    }

    @Transactional
    public VerifyResponse verifyInstallation(UUID actorUserId, UUID organizationId, UUID configId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.TRACKING_MANAGE);
        TrackingConfiguration config = configRepository.findByIdAndOrganizationId(configId, organizationId)
                .orElseThrow(() -> new NotFoundException("Tracking configuration not found."));

        if (config.getWebsiteId() == null) {
            throw new BadRequestException(
                    "This GTM configuration is not linked to a website. Link a website to verify remote installation.");
        }

        Website website = websiteRepository.findByIdAndOrganizationId(config.getWebsiteId(), organizationId)
                .orElseThrow(() -> new NotFoundException("Linked website not found."));

        URI targetUri;
        try {
            targetUri = URI.create(website.getUrl());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Website URL is invalid: " + website.getUrl());
        }

        SafeFetchResult fetch = safeHttpClient.fetch(targetUri);
        Instant now = Instant.now();
        config.setLastValidatedAt(now);

        if (!fetch.success() || fetch.body() == null) {
            config.setInstallationStatus(InstallationStatus.FAILED);
            configRepository.save(config);
            auditService.record(actorUserId, organizationId, AuditAction.TRACKING_CONFIG_VERIFIED,
                    "TrackingConfiguration", config.getId(),
                    Map.of("status", "FAILED", "reason", "Website unreachable or blocked"));
            return new VerifyResponse(
                    config.getId(),
                    InstallationStatus.FAILED,
                    false,
                    false,
                    website.getUrl(),
                    "Could not reach website URL (HTTP " + fetch.statusCode() + ").",
                    now
            );
        }

        String html = fetch.body();
        boolean containerDetected = html.contains(config.getContainerId());
        boolean dataLayerDetected = html.contains("dataLayer");

        InstallationStatus nextStatus;
        String message;
        if (containerDetected && dataLayerDetected) {
            nextStatus = InstallationStatus.VERIFIED;
            message = "GTM container " + config.getContainerId() + " and dataLayer detected on " + website.getUrl();
        } else if (containerDetected) {
            nextStatus = InstallationStatus.INSTALLED;
            message = "GTM container " + config.getContainerId() + " detected, but dataLayer initialization was not found.";
        } else {
            nextStatus = InstallationStatus.FAILED;
            message = "GTM container " + config.getContainerId() + " was not detected in the page HTML of " + website.getUrl();
        }

        config.setInstallationStatus(nextStatus);
        configRepository.save(config);

        auditService.record(actorUserId, organizationId, AuditAction.TRACKING_CONFIG_VERIFIED,
                "TrackingConfiguration", config.getId(),
                Map.of("status", nextStatus.name(), "containerDetected", containerDetected, "dataLayerDetected", dataLayerDetected));

        return new VerifyResponse(
                config.getId(),
                nextStatus,
                containerDetected,
                dataLayerDetected,
                website.getUrl(),
                message,
                now
        );
    }

    private ConfigResponse toResponse(TrackingConfiguration config) {
        String websiteName = null;
        String websiteDomain = null;
        if (config.getWebsiteId() != null) {
            var site = websiteRepository.findByIdAndOrganizationId(config.getWebsiteId(), config.getOrganizationId());
            if (site.isPresent()) {
                websiteName = site.get().getName();
                websiteDomain = site.get().getDomain();
            }
        }
        return ConfigResponse.from(config, websiteName, websiteDomain);
    }

    private Map<String, Boolean> sanitizeConsentMap(Map<String, Boolean> raw) {
        Map<String, Boolean> clean = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            if (k != null && !k.isBlank() && v != null) {
                clean.put(k.trim().toLowerCase(), v);
            }
        });
        return clean;
    }

    private String buildEnvQuery(TrackingConfiguration config) {
        if (config.getEnvironmentId() == null || config.getEnvironmentId().isBlank()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (config.getAuthToken() != null && !config.getAuthToken().isBlank()) {
            String decrypted = encryptionService.decrypt(config.getAuthToken());
            sb.append("&gtm_auth=").append(decrypted);
        }
        sb.append("&gtm_preview=").append(config.getEnvironmentId()).append("&gtm_cookies_win=x");
        return sb.toString();
    }

    private String buildConsentInitSnippet(TrackingConfiguration config) {
        if (!config.isConsentRequired()) {
            return "";
        }
        Map<String, Boolean> consent = config.getConsentConfiguration();
        boolean analytics = consent != null && Boolean.TRUE.equals(consent.get("analytics"));
        boolean marketing = consent != null && Boolean.TRUE.equals(consent.get("marketing"));
        return "window.dataLayer=window.dataLayer||[];function gtag(){dataLayer.push(arguments);}" +
                "gtag('consent','default',{'analytics_storage':'" + (analytics ? "granted" : "denied") +
                "','ad_storage':'" + (marketing ? "granted" : "denied") +
                "','ad_user_data':'" + (marketing ? "granted" : "denied") +
                "','ad_personalization':'" + (marketing ? "granted" : "denied") + "'});";
    }
}
