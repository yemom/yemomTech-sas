package com.YemomBizGrow.tracking;

import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.common.exception.BadRequestException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TrackingConfigurationServiceTest {

    @Mock private TrackingConfigurationRepository configRepository;
    @Mock private WebsiteRepository websiteRepository;
    @Mock private AccessControlService accessControlService;
    @Mock private AuditService auditService;
    @Mock private EncryptionService encryptionService;
    @Mock private SafeHttpClient safeHttpClient;

    private TrackingConfigurationService service;
    private UUID userId;
    private UUID orgId;
    private UUID websiteId;

    @BeforeEach
    void setUp() {
        service = new TrackingConfigurationService(
                configRepository, websiteRepository, accessControlService,
                auditService, encryptionService, safeHttpClient
        );
        userId = UUID.randomUUID();
        orgId = UUID.randomUUID();
        websiteId = UUID.randomUUID();
    }

    @Test
    void upsertEncryptsAuthTokenAndNeverExposesIt() {
        Website site = new Website();
        site.setId(websiteId);
        site.setOrganizationId(orgId);
        site.setName("Main Site");
        site.setDomain("example.com");
        site.setUrl("https://example.com");

        when(websiteRepository.findByIdAndOrganizationId(websiteId, orgId)).thenReturn(Optional.of(site));
        when(configRepository.findByOrganizationIdAndWebsiteIdAndProvider(orgId, websiteId, TrackingProvider.GOOGLE_TAG_MANAGER))
                .thenReturn(Optional.empty());
        when(encryptionService.encrypt("secretToken123")).thenReturn("ENC_secretToken123");
        when(configRepository.save(any())).thenAnswer(inv -> {
            TrackingConfiguration c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        ConfigResponse resp = service.upsert(userId, orgId, new UpsertRequest(
                websiteId, "gtm-ab1234", "env-2", "secretToken123",
                true, Map.of("analytics", true, "marketing", false), true
        ));

        verify(accessControlService).requirePermission(userId, orgId, Permission.TRACKING_MANAGE);
        assertThat(resp.containerId()).isEqualTo("GTM-AB1234");
        assertThat(resp.hasAuthToken()).isTrue();
        assertThat(resp.consentRequired()).isTrue();
        assertThat(resp.installationStatus()).isEqualTo(InstallationStatus.PENDING);
    }

    @Test
    void getSnippetsIncludesConsentDefaultWhenConsentRequired() {
        UUID configId = UUID.randomUUID();
        TrackingConfiguration config = new TrackingConfiguration();
        config.setId(configId);
        config.setOrganizationId(orgId);
        config.setContainerId("GTM-TEST123");
        config.setConsentRequired(true);
        config.setConsentConfiguration(Map.of("analytics", true, "marketing", false));

        when(configRepository.findByIdAndOrganizationId(configId, orgId)).thenReturn(Optional.of(config));

        SnippetResponse snippets = service.getSnippets(userId, orgId, configId);
        assertThat(snippets.headSnippet()).contains("GTM-TEST123");
        assertThat(snippets.headSnippet()).contains("gtag('consent','default'");
        assertThat(snippets.headSnippet()).contains("'analytics_storage':'granted'");
        assertThat(snippets.headSnippet()).contains("'ad_storage':'denied'");
        assertThat(snippets.bodySnippet()).contains("ns.html?id=GTM-TEST123");
    }

    @Test
    void verifyInstallationMarksVerifiedWhenGtmAndDataLayerFound() {
        UUID configId = UUID.randomUUID();
        TrackingConfiguration config = new TrackingConfiguration();
        config.setId(configId);
        config.setOrganizationId(orgId);
        config.setWebsiteId(websiteId);
        config.setContainerId("GTM-TEST123");

        Website site = new Website();
        site.setId(websiteId);
        site.setOrganizationId(orgId);
        site.setUrl("https://example.com");

        when(configRepository.findByIdAndOrganizationId(configId, orgId)).thenReturn(Optional.of(config));
        when(websiteRepository.findByIdAndOrganizationId(websiteId, orgId)).thenReturn(Optional.of(site));
        when(safeHttpClient.fetch(URI.create("https://example.com"))).thenReturn(
                new SafeFetchResult(
                        URI.create("https://example.com"),
                        URI.create("https://example.com"),
                        200, "text/html",
                        "<html><script>window.dataLayer=[];/* GTM-TEST123 */</script></html>",
                        120L, List.of(), true
                )
        );
        when(configRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        VerifyResponse result = service.verifyInstallation(userId, orgId, configId);
        assertThat(result.installationStatus()).isEqualTo(InstallationStatus.VERIFIED);
        assertThat(result.containerIdDetected()).isTrue();
        assertThat(result.dataLayerDetected()).isTrue();
    }

    @Test
    void verifyInstallationRequiresLinkedWebsite() {
        UUID configId = UUID.randomUUID();
        TrackingConfiguration config = new TrackingConfiguration();
        config.setId(configId);
        config.setOrganizationId(orgId);
        config.setWebsiteId(null);

        when(configRepository.findByIdAndOrganizationId(configId, orgId)).thenReturn(Optional.of(config));

        assertThatThrownBy(() -> service.verifyInstallation(userId, orgId, configId))
                .isInstanceOf(BadRequestException.class);
    }
}
