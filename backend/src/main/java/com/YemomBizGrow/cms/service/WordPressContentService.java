package com.YemomBizGrow.cms.service;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPage;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPagedList;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPost;
import com.YemomBizGrow.cms.client.WordPressRestClient;
import com.YemomBizGrow.cms.dto.WordPressContentCreateRequest;
import com.YemomBizGrow.cms.dto.WordPressContentPageResponse;
import com.YemomBizGrow.cms.dto.WordPressContentUpdateRequest;
import com.YemomBizGrow.cms.dto.WordPressPageResponse;
import com.YemomBizGrow.cms.dto.WordPressPostResponse;
import com.YemomBizGrow.cms.dto.WordPressSyncSummaryResponse;
import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsConnectionStatus;
import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.exception.CmsProviderException;
import com.YemomBizGrow.cms.mapper.WordPressContentMapper;
import com.YemomBizGrow.cms.repository.CmsConnectionRepository;
import com.YemomBizGrow.common.exception.ConflictException;
import com.YemomBizGrow.integration.google.EncryptionService;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.organization.OrganizationReadService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class WordPressContentService {

    private final WordPressConnectionService connectionService;
    private final CmsConnectionRepository connectionRepository;
    private final AccessControlService accessControl;
    private final OrganizationReadService organizationReadService;
    private final EncryptionService encryptionService;
    private final WordPressRestClient wordPressClient;
    private final WordPressContentMapper mapper;
    private final WordPressSyncService syncService;
    private final AuditService auditService;

    public WordPressContentService(WordPressConnectionService connectionService,
                                   CmsConnectionRepository connectionRepository,
                                   AccessControlService accessControl,
                                   OrganizationReadService organizationReadService,
                                   EncryptionService encryptionService,
                                   WordPressRestClient wordPressClient,
                                   WordPressContentMapper mapper,
                                   WordPressSyncService syncService,
                                   AuditService auditService) {
        this.connectionService = connectionService;
        this.connectionRepository = connectionRepository;
        this.accessControl = accessControl;
        this.organizationReadService = organizationReadService;
        this.encryptionService = encryptionService;
        this.wordPressClient = wordPressClient;
        this.mapper = mapper;
        this.syncService = syncService;
        this.auditService = auditService;
    }

    /* --------------------------------- Posts --------------------------------- */

    public WordPressContentPageResponse<WordPressPostResponse> listPosts(
            UUID actorId, UUID organizationId, UUID connectionId,
            int page, int perPage, String search, String status, String orderBy, String order) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPagedList<WpPost> res = wordPressClient.listPosts(
                    conn.getSiteUrl(), conn.getUsername(), secret, page, perPage, search, status, orderBy, order);
            var items = res.items().stream().map(p -> mapper.toPostResponse(p, conn.getSiteUrl())).toList();
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.LIST_POSTS, CmsResourceType.POST, null);
            return new WordPressContentPageResponse<>(items, Math.max(1, page), Math.min(100, Math.max(1, perPage)),
                    res.total(), res.totalPages());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.LIST_POSTS, CmsResourceType.POST, null, ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPostResponse getPost(UUID actorId, UUID organizationId, UUID connectionId, long postId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPost post = wordPressClient.getPost(conn.getSiteUrl(), conn.getUsername(), secret, postId);
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.GET_POST, CmsResourceType.POST, String.valueOf(postId));
            return mapper.toPostResponse(post, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.GET_POST, CmsResourceType.POST, String.valueOf(postId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPostResponse createPost(UUID actorId, UUID organizationId, UUID connectionId,
                                            WordPressContentCreateRequest request) {
        String targetStatus = normalizeStatus(request.status(), "draft");
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        if ("publish".equals(targetStatus)) {
            accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        }
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        Map<String, Object> payload = buildCreatePayload(request, targetStatus, false);
        CmsSyncOperation op = "publish".equals(targetStatus) ? CmsSyncOperation.PUBLISH_POST : CmsSyncOperation.CREATE_POST;
        try {
            WpPost created = wordPressClient.createPost(conn.getSiteUrl(), conn.getUsername(), secret, payload);
            syncService.recordSuccess(conn.getId(), organizationId, actorId, op, CmsResourceType.POST,
                    String.valueOf(created.id()));
            auditService.record(actorId, organizationId,
                    "publish".equals(targetStatus) ? AuditAction.CMS_CONTENT_PUBLISHED : AuditAction.CMS_CONTENT_CREATED,
                    "cms_post", conn.getId(), Map.of("remotePostId", String.valueOf(created.id()), "status", targetStatus));
            return mapper.toPostResponse(created, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId, op, CmsResourceType.POST,
                    null, ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPostResponse updatePost(UUID actorId, UUID organizationId, UUID connectionId,
                                            long postId, WordPressContentUpdateRequest request) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        if ("publish".equalsIgnoreCase(request.status())) {
            accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        }
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        Map<String, Object> payload = buildUpdatePayload(request, false);
        CmsSyncOperation op = "publish".equalsIgnoreCase(request.status())
                ? CmsSyncOperation.PUBLISH_POST : CmsSyncOperation.UPDATE_POST;
        try {
            WpPost updated = wordPressClient.updatePost(conn.getSiteUrl(), conn.getUsername(), secret, postId, payload);
            syncService.recordSuccess(conn.getId(), organizationId, actorId, op, CmsResourceType.POST,
                    String.valueOf(postId));
            auditService.record(actorId, organizationId,
                    "publish".equalsIgnoreCase(request.status())
                            ? AuditAction.CMS_CONTENT_PUBLISHED : AuditAction.CMS_CONTENT_UPDATED,
                    "cms_post", conn.getId(), Map.of("remotePostId", String.valueOf(postId)));
            return mapper.toPostResponse(updated, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId, op, CmsResourceType.POST,
                    String.valueOf(postId), ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPostResponse publishPost(UUID actorId, UUID organizationId, UUID connectionId, long postId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPost existing = wordPressClient.getPost(conn.getSiteUrl(), conn.getUsername(), secret, postId);
            if ("publish".equalsIgnoreCase(existing.status())) {
                throw new ConflictException("This WordPress post is already published.");
            }
            WpPost published = wordPressClient.updatePost(
                    conn.getSiteUrl(), conn.getUsername(), secret, postId, Map.of("status", "publish"));
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.PUBLISH_POST, CmsResourceType.POST, String.valueOf(postId));
            auditService.record(actorId, organizationId, AuditAction.CMS_CONTENT_PUBLISHED,
                    "cms_post", conn.getId(), Map.of("remotePostId", String.valueOf(postId)));
            return mapper.toPostResponse(published, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.PUBLISH_POST, CmsResourceType.POST, String.valueOf(postId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public void deletePost(UUID actorId, UUID organizationId, UUID connectionId, long postId, boolean force) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            wordPressClient.deletePost(conn.getSiteUrl(), conn.getUsername(), secret, postId, force);
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.DELETE_POST, CmsResourceType.POST, String.valueOf(postId));
            auditService.record(actorId, organizationId, AuditAction.CMS_CONTENT_DELETED,
                    "cms_post", conn.getId(), Map.of("remotePostId", String.valueOf(postId), "force", force));
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.DELETE_POST, CmsResourceType.POST, String.valueOf(postId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    /* --------------------------------- Pages --------------------------------- */

    public WordPressContentPageResponse<WordPressPageResponse> listPages(
            UUID actorId, UUID organizationId, UUID connectionId,
            int page, int perPage, String search, String status, String orderBy, String order) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPagedList<WpPage> res = wordPressClient.listPages(
                    conn.getSiteUrl(), conn.getUsername(), secret, page, perPage, search, status, orderBy, order);
            var items = res.items().stream().map(p -> mapper.toPageResponse(p, conn.getSiteUrl())).toList();
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.LIST_PAGES, CmsResourceType.PAGE, null);
            return new WordPressContentPageResponse<>(items, Math.max(1, page), Math.min(100, Math.max(1, perPage)),
                    res.total(), res.totalPages());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.LIST_PAGES, CmsResourceType.PAGE, null, ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPageResponse getPage(UUID actorId, UUID organizationId, UUID connectionId, long pageId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_VIEW);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPage page = wordPressClient.getPage(conn.getSiteUrl(), conn.getUsername(), secret, pageId);
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.GET_PAGE, CmsResourceType.PAGE, String.valueOf(pageId));
            return mapper.toPageResponse(page, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.GET_PAGE, CmsResourceType.PAGE, String.valueOf(pageId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPageResponse createPage(UUID actorId, UUID organizationId, UUID connectionId,
                                            WordPressContentCreateRequest request) {
        String targetStatus = normalizeStatus(request.status(), "draft");
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        if ("publish".equals(targetStatus)) {
            accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        }
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        Map<String, Object> payload = buildCreatePayload(request, targetStatus, true);
        CmsSyncOperation op = "publish".equals(targetStatus) ? CmsSyncOperation.PUBLISH_PAGE : CmsSyncOperation.CREATE_PAGE;
        try {
            WpPage created = wordPressClient.createPage(conn.getSiteUrl(), conn.getUsername(), secret, payload);
            syncService.recordSuccess(conn.getId(), organizationId, actorId, op, CmsResourceType.PAGE,
                    String.valueOf(created.id()));
            auditService.record(actorId, organizationId,
                    "publish".equals(targetStatus) ? AuditAction.CMS_CONTENT_PUBLISHED : AuditAction.CMS_CONTENT_CREATED,
                    "cms_page", conn.getId(), Map.of("remotePageId", String.valueOf(created.id()), "status", targetStatus));
            return mapper.toPageResponse(created, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId, op, CmsResourceType.PAGE,
                    null, ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPageResponse updatePage(UUID actorId, UUID organizationId, UUID connectionId,
                                            long pageId, WordPressContentUpdateRequest request) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        if ("publish".equalsIgnoreCase(request.status())) {
            accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        }
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        Map<String, Object> payload = buildUpdatePayload(request, true);
        CmsSyncOperation op = "publish".equalsIgnoreCase(request.status())
                ? CmsSyncOperation.PUBLISH_PAGE : CmsSyncOperation.UPDATE_PAGE;
        try {
            WpPage updated = wordPressClient.updatePage(conn.getSiteUrl(), conn.getUsername(), secret, pageId, payload);
            syncService.recordSuccess(conn.getId(), organizationId, actorId, op, CmsResourceType.PAGE,
                    String.valueOf(pageId));
            auditService.record(actorId, organizationId,
                    "publish".equalsIgnoreCase(request.status())
                            ? AuditAction.CMS_CONTENT_PUBLISHED : AuditAction.CMS_CONTENT_UPDATED,
                    "cms_page", conn.getId(), Map.of("remotePageId", String.valueOf(pageId)));
            return mapper.toPageResponse(updated, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId, op, CmsResourceType.PAGE,
                    String.valueOf(pageId), ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public WordPressPageResponse publishPage(UUID actorId, UUID organizationId, UUID connectionId, long pageId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_PUBLISH);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPage existing = wordPressClient.getPage(conn.getSiteUrl(), conn.getUsername(), secret, pageId);
            if ("publish".equalsIgnoreCase(existing.status())) {
                throw new ConflictException("This WordPress page is already published.");
            }
            WpPage published = wordPressClient.updatePage(
                    conn.getSiteUrl(), conn.getUsername(), secret, pageId, Map.of("status", "publish"));
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.PUBLISH_PAGE, CmsResourceType.PAGE, String.valueOf(pageId));
            auditService.record(actorId, organizationId, AuditAction.CMS_CONTENT_PUBLISHED,
                    "cms_page", conn.getId(), Map.of("remotePageId", String.valueOf(pageId)));
            return mapper.toPageResponse(published, conn.getSiteUrl());
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.PUBLISH_PAGE, CmsResourceType.PAGE, String.valueOf(pageId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    public void deletePage(UUID actorId, UUID organizationId, UUID connectionId, long pageId, boolean force) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            wordPressClient.deletePage(conn.getSiteUrl(), conn.getUsername(), secret, pageId, force);
            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.DELETE_PAGE, CmsResourceType.PAGE, String.valueOf(pageId));
            auditService.record(actorId, organizationId, AuditAction.CMS_CONTENT_DELETED,
                    "cms_page", conn.getId(), Map.of("remotePageId", String.valueOf(pageId), "force", force));
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.DELETE_PAGE, CmsResourceType.PAGE, String.valueOf(pageId),
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    /* --------------------------------- Sync --------------------------------- */

    @Transactional
    public WordPressSyncSummaryResponse sync(UUID actorId, UUID organizationId, UUID connectionId) {
        accessControl.requirePermission(actorId, organizationId, Permission.CMS_MANAGE);
        organizationReadService.requireActive(organizationId);
        CmsConnection conn = requireActiveConnection(organizationId, connectionId);
        String secret = decryptSecret(conn);

        try {
            WpPagedList<WpPost> posts = wordPressClient.listPosts(
                    conn.getSiteUrl(), conn.getUsername(), secret, 1, 1, null, null, null, null);
            WpPagedList<WpPage> pages = wordPressClient.listPages(
                    conn.getSiteUrl(), conn.getUsername(), secret, 1, 1, null, null, null, null);
            Instant now = Instant.now();
            conn.setConnectionStatus(CmsConnectionStatus.CONNECTED);
            conn.setLastSyncedAt(now);
            conn.setLastErrorCode(null);
            conn.setLastErrorMessage(null);
            conn.setUpdatedBy(actorId);
            connectionRepository.save(conn);

            syncService.recordSuccess(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.SYNC, CmsResourceType.CONNECTION, null);
            return new WordPressSyncSummaryResponse(conn.getId(), conn.getConnectionStatus(),
                    posts.total(), pages.total(), now);
        } catch (CmsProviderException ex) {
            syncService.recordFailure(conn.getId(), organizationId, actorId,
                    CmsSyncOperation.SYNC, CmsResourceType.CONNECTION, null,
                    ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }

    /* -------------------------------- Helpers -------------------------------- */

    private CmsConnection requireActiveConnection(UUID organizationId, UUID connectionId) {
        CmsConnection conn = connectionService.findScoped(organizationId, connectionId);
        if (conn.getConnectionStatus() == CmsConnectionStatus.DISCONNECTED
                || conn.getEncryptedCredential() == null
                || conn.getEncryptedCredential().isBlank()) {
            throw new ConflictException("This WordPress connection is disconnected.");
        }
        return conn;
    }

    private String decryptSecret(CmsConnection conn) {
        return encryptionService.decrypt(conn.getEncryptedCredential());
    }

    private String normalizeStatus(String status, String fallback) {
        return (status == null || status.isBlank()) ? fallback : status.trim().toLowerCase();
    }

    private Map<String, Object> buildCreatePayload(WordPressContentCreateRequest req, String status, boolean isPage) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", req.title().trim());
        payload.put("content", req.content());
        payload.put("status", status);
        if (req.slug() != null && !req.slug().isBlank()) payload.put("slug", req.slug().trim());
        if (req.excerpt() != null) payload.put("excerpt", req.excerpt());
        if (isPage) {
            if (req.parent() != null) payload.put("parent", req.parent());
            if (req.template() != null && !req.template().isBlank()) payload.put("template", req.template().trim());
        } else {
            if (req.categories() != null && !req.categories().isEmpty()) payload.put("categories", req.categories());
            if (req.tags() != null && !req.tags().isEmpty()) payload.put("tags", req.tags());
        }
        return payload;
    }

    private Map<String, Object> buildUpdatePayload(WordPressContentUpdateRequest req, boolean isPage) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (req.title() != null) payload.put("title", req.title().trim());
        if (req.content() != null) payload.put("content", req.content());
        if (req.slug() != null && !req.slug().isBlank()) payload.put("slug", req.slug().trim());
        if (req.excerpt() != null) payload.put("excerpt", req.excerpt());
        if (req.status() != null && !req.status().isBlank()) payload.put("status", req.status().trim().toLowerCase());
        if (isPage) {
            if (req.parent() != null) payload.put("parent", req.parent());
            if (req.template() != null) payload.put("template", req.template().trim());
        } else {
            if (req.categories() != null) payload.put("categories", req.categories());
            if (req.tags() != null) payload.put("tags", req.tags());
        }
        return payload;
    }
}
