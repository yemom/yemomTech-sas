package com.YemomBizGrow.cms.service;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpSiteIndex;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpUser;
import com.YemomBizGrow.cms.client.WordPressRestClient;
import com.YemomBizGrow.cms.dto.WordPressConnectionRequest;
import com.YemomBizGrow.cms.dto.WordPressConnectionResponse;
import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsConnectionStatus;
import com.YemomBizGrow.cms.entity.CmsProvider;
import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.exception.CmsProviderException;
import com.YemomBizGrow.cms.repository.CmsConnectionRepository;
import com.YemomBizGrow.cms.validation.WordPressUrlValidator;
import com.YemomBizGrow.common.exception.ConflictException;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.integration.google.EncryptionService;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.organization.OrganizationReadService;
import com.YemomBizGrow.website.WebsiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WordPressConnectionService {

    private static final Logger log = LoggerFactory.getLogger(WordPressConnectionService.class);

    private final CmsConnectionRepository connectionRepository;
    private final WebsiteRepository websiteRepository;
    private final AccessControlService accessControl;
    private final OrganizationReadService organizationReadService;
    private final EncryptionService encryptionService;
    private final WordPressUrlValidator urlValidator;
    private final WordPressRestClient wordPressClient;
    private final WordPressSyncService syncService;
    private final AuditService auditService;

    public WordPressConnectionService(CmsConnectionRepository connectionRepository,
                                      WebsiteRepository websiteRepository,
                                      AccessControlService accessControl,
                                      OrganizationReadService organizationReadService,
                                      EncryptionService encryptionService,
                                      WordPressUrlValidator urlValidator,
                                      WordPressRestClient wordPressClient,
                                      WordPressSyncService syncService,
                                      AuditService auditService) {
        this.connectionRepository = connectionRepository;
        this.websiteRepository = websiteRepository;
        this.accessControl = accessControl;
        this.organizationReadService = organizationReadService;
        this.encryptionService = encryptionService;
        this.urlValidator = urlValidator;
        this.wordPressClient = wordPressClient;
        this.syncService = syncService;
        this.auditService = auditService;
    }

    @Transactional
    public WordPressConnectionResponse connect(UUID actorId, UUID organizationId, WordPressConnectionRequest request) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);

        if (request.websiteId() != null) {
            websiteRepository.findByIdAndOrganizationId(request.websiteId(), organizationId)
                    .orElseThrow(() -> NotFoundException.resource("Website"));
        }

        WordPressUrlValidator.ValidatedSiteUrl validated = urlValidator.validateAndNormalize(request.siteUrl());
        String normalizedUrl = validated.normalizedUrl();
        String username = request.username().trim();
        String appPassword = request.applicationPassword().trim();

        var existingOpt = connectionRepository.findByOrganizationIdAndProviderAndSiteUrl(
                organizationId, CmsProvider.WORDPRESS, normalizedUrl);
        if (existingOpt.isPresent() && existingOpt.get().getConnectionStatus() == CmsConnectionStatus.CONNECTED) {
            throw new ConflictException("This WordPress site is already connected to this organization.");
        }

        // Validate against live WordPress REST API before persisting
        WpSiteIndex siteIndex = wordPressClient.fetchSiteIndex(normalizedUrl);
        WpUser wpUser = wordPressClient.fetchCurrentUser(normalizedUrl, username, appPassword);

        String encrypted = encryptionService.encrypt(appPassword);
        String siteName = (siteIndex != null && siteIndex.name() != null && !siteIndex.name().isBlank())
                ? siteIndex.name().trim()
                : validated.uri().getHost();

        CmsConnection conn = existingOpt.orElseGet(CmsConnection::new);
        conn.setOrganizationId(organizationId);
        conn.setWebsiteId(request.websiteId());
        conn.setProvider(CmsProvider.WORDPRESS);
        conn.setSiteUrl(normalizedUrl);
        conn.setSiteName(siteName.length() > 255 ? siteName.substring(0, 255) : siteName);
        conn.setUsername(username);
        conn.setEncryptedCredential(encrypted);
        conn.setConnectionStatus(CmsConnectionStatus.CONNECTED);
        conn.setRemoteUserId(wpUser.id());
        conn.setRemoteUserName(wpUser.name() != null ? wpUser.name() : username);
        conn.setLastErrorCode(null);
        conn.setLastErrorMessage(null);
        conn.setLastValidatedAt(Instant.now());
        if (conn.getCreatedBy() == null) {
            conn.setCreatedBy(actorId);
        }
        conn.setUpdatedBy(actorId);

        CmsConnection saved = connectionRepository.save(conn);
        syncService.recordSuccess(saved.getId(), organizationId, actorId,
                CmsSyncOperation.CONNECT, CmsResourceType.CONNECTION, String.valueOf(wpUser.id()));
        auditService.record(actorId, organizationId, AuditAction.CMS_WORDPRESS_CONNECTED,
                "cms_connection", saved.getId(), Map.of("siteUrl", saved.getSiteUrl()));
        log.info("Connected WordPress site org={} connectionId={}", organizationId, saved.getId());

        return WordPressConnectionResponse.from(saved);
    }

    public List<WordPressConnectionResponse> list(UUID actorId, UUID organizationId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        return connectionRepository.findAllByOrganizationIdOrderByCreatedAtDesc(organizationId)
                .stream()
                .map(WordPressConnectionResponse::from)
                .toList();
    }

    public WordPressConnectionResponse get(UUID actorId, UUID organizationId, UUID connectionId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        return WordPressConnectionResponse.from(findScoped(organizationId, connectionId));
    }

    /**
     * Re-validates an existing WordPress connection against the live REST API.
     * Uses {@code noRollbackFor = CmsProviderException.class} so that status transitions
     * to {@code INVALID_CREDENTIALS} / {@code UNREACHABLE} / {@code ERROR} are committed
     * alongside the {@code REQUIRES_NEW} failure sync log when upstream validation fails.
     */
    @Transactional(noRollbackFor = CmsProviderException.class)
    public WordPressConnectionResponse validate(UUID actorId, UUID organizationId, UUID connectionId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = findScoped(organizationId, connectionId);

        if (conn.getConnectionStatus() == CmsConnectionStatus.DISCONNECTED
                || conn.getEncryptedCredential() == null
                || conn.getEncryptedCredential().isBlank()) {
            throw new ConflictException("Connection is disconnected. Reconnect with a WordPress Application Password.");
        }

        String appPassword = encryptionService.decrypt(conn.getEncryptedCredential());
        try {
            WpSiteIndex siteIndex = wordPressClient.fetchSiteIndex(conn.getSiteUrl());
            WpUser wpUser = wordPressClient.fetchCurrentUser(conn.getSiteUrl(), conn.getUsername(), appPassword);

            if (siteIndex != null && siteIndex.name() != null && !siteIndex.name().isBlank()) {
                String siteName = siteIndex.name().trim();
                conn.setSiteName(siteName.length() > 255 ? siteName.substring(0, 255) : siteName);
            }
            conn.setRemoteUserId(wpUser.id());
            conn.setRemoteUserName(wpUser.name() != null ? wpUser.name() : conn.getUsername());
            conn.setConnectionStatus(CmsConnectionStatus.CONNECTED);
            conn.setLastErrorCode(null);
            conn.setLastErrorMessage(null);
            conn.setLastValidatedAt(Instant.now());
            conn.setUpdatedBy(actorId);
            CmsConnection saved = connectionRepository.save(conn);

            syncService.recordSuccess(saved.getId(), organizationId, actorId,
                    CmsSyncOperation.VALIDATE_CONNECTION, CmsResourceType.CONNECTION, String.valueOf(wpUser.id()));
            auditService.record(actorId, organizationId, AuditAction.CMS_WORDPRESS_VALIDATED,
                    "cms_connection", saved.getId(), Map.of("status", "CONNECTED"));
            return WordPressConnectionResponse.from(saved);
        } catch (CmsProviderException ex) {
            CmsConnectionStatus mapped = switch (ex.getErrorCode()) {
                case "CMS_AUTHENTICATION_FAILED", "CMS_PERMISSION_DENIED" -> CmsConnectionStatus.INVALID_CREDENTIALS;
                case "CMS_CONNECTION_UNREACHABLE", "CMS_REQUEST_TIMEOUT" -> CmsConnectionStatus.UNREACHABLE;
                default -> CmsConnectionStatus.ERROR;
            };
            conn.setConnectionStatus(mapped);
            conn.setLastErrorCode(ex.getErrorCode());
            conn.setLastErrorMessage(ex.getMessage());
            conn.setUpdatedBy(actorId);
            connectionRepository.save(conn);

            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.VALIDATE_CONNECTION, CmsResourceType.CONNECTION, null,
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    @Transactional
    public WordPressConnectionResponse disconnect(UUID actorId, UUID organizationId, UUID connectionId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = findScoped(organizationId, connectionId);

        conn.setConnectionStatus(CmsConnectionStatus.DISCONNECTED);
        conn.setEncryptedCredential("");
        conn.setLastErrorCode(null);
        conn.setLastErrorMessage(null);
        conn.setUpdatedBy(actorId);

        CmsConnection saved = connectionRepository.save(conn);
        syncService.recordSuccess(saved.getId(), organizationId, actorId,
                CmsSyncOperation.DISCONNECT, CmsResourceType.CONNECTION, null);
        auditService.record(actorId, organizationId, AuditAction.CMS_WORDPRESS_DISCONNECTED,
                "cms_connection", saved.getId(), Map.of("siteUrl", saved.getSiteUrl()));
        return WordPressConnectionResponse.from(saved);
    }

    @Transactional
    public void delete(UUID actorId, UUID organizationId, UUID connectionId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = findScoped(organizationId, connectionId);

        if (conn.getConnectionStatus() == CmsConnectionStatus.CONNECTED) {
            throw new ConflictException("Disconnect the WordPress connection before deleting it.");
        }

        connectionRepository.delete(conn);
        auditService.record(actorId, organizationId, AuditAction.CMS_WORDPRESS_DELETED,
                "cms_connection", connectionId, Map.of("siteUrl", conn.getSiteUrl()));
    }

    public CmsConnection findScoped(UUID organizationId, UUID connectionId) {
        return connectionRepository.findByIdAndOrganizationId(connectionId, organizationId)
                .orElseThrow(() -> NotFoundException.resource("WordPress connection"));
    }
}
