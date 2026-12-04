package com.YemomBizGrow.cms;

import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPost;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpRenderedRawField;
import com.YemomBizGrow.cms.client.WordPressRestClient;
import com.YemomBizGrow.cms.dto.WordPressContentCreateRequest;
import com.YemomBizGrow.cms.dto.WordPressPostResponse;
import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsConnectionStatus;
import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.exception.CmsProviderException;
import com.YemomBizGrow.cms.mapper.WordPressContentMapper;
import com.YemomBizGrow.cms.repository.CmsConnectionRepository;
import com.YemomBizGrow.cms.service.WordPressConnectionService;
import com.YemomBizGrow.cms.service.WordPressContentService;
import com.YemomBizGrow.cms.service.WordPressSyncService;
import com.YemomBizGrow.common.exception.ConflictException;
import com.YemomBizGrow.common.exception.ForbiddenException;
import com.YemomBizGrow.integration.google.EncryptionService;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.organization.OrganizationReadService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WordPressServiceTest {

    @Mock private WordPressConnectionService connectionService;
    @Mock private CmsConnectionRepository connectionRepository;
    @Mock private AccessControlService accessControl;
    @Mock private OrganizationReadService organizationReadService;
    @Mock private EncryptionService encryptionService;
    @Mock private WordPressRestClient wordPressClient;
    @Mock private WordPressSyncService syncService;
    @Mock private AuditService auditService;

    private WordPressContentMapper mapper;
    private WordPressContentService contentService;

    @BeforeEach
    void setUp() {
        mapper = new WordPressContentMapper();
        contentService = new WordPressContentService(
                connectionService, connectionRepository, accessControl,
                organizationReadService, encryptionService, wordPressClient,
                mapper, syncService, auditService);
    }

    @Test
    @DisplayName("marks rawEditable=false when WordPress omits raw fields")
    void marksRawEditableFalseWhenRawOmitted() {
        WpPost post = new WpPost(
                1L, "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "hello", "publish", "https://example.com/hello",
                new WpRenderedRawField(null, "Hello"),
                new WpRenderedRawField(null, "<p>Rendered only</p>"),
                new WpRenderedRawField(null, "Excerpt"),
                1L, 0L, List.of(), List.of());

        WordPressPostResponse mapped = mapper.toPostResponse(post, "https://example.com");
        assertThat(mapped.rawEditable()).isFalse();
        assertThat(mapped.contentRaw()).isNull();
        assertThat(mapped.contentRendered()).isEqualTo("<p>Rendered only</p>");
    }

    @Test
    @DisplayName("requires CMS_PUBLISH permission when creating a post with publish status")
    void requiresPublishPermission() {
        UUID actorId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID connId = UUID.randomUUID();

        when(accessControl.requirePermission(actorId, orgId, Permission.CMS_MANAGE)).thenReturn(null);
        doThrow(ForbiddenException.defaultDenied())
                .when(accessControl).requirePermission(actorId, orgId, Permission.CMS_PUBLISH);

        var req = new WordPressContentCreateRequest("Title", "<p>Body</p>", null, null, "publish", null, null, null, null);
        assertThatThrownBy(() -> contentService.createPost(actorId, orgId, connId, req))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("blocks content operations on a DISCONNECTED connection")
    void blocksDisconnectedConnection() {
        UUID actorId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID connId = UUID.randomUUID();

        CmsConnection conn = new CmsConnection();
        conn.setId(connId);
        conn.setOrganizationId(orgId);
        conn.setConnectionStatus(CmsConnectionStatus.DISCONNECTED);
        conn.setEncryptedCredential("");

        when(connectionService.findScoped(orgId, connId)).thenReturn(conn);

        assertThatThrownBy(() -> contentService.listPosts(actorId, orgId, connId, 1, 10, null, null, null, null))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("disconnected");
    }

    @Test
    @DisplayName("prevents duplicate publish when post is already published")
    void preventsDuplicatePublishPost() {
        UUID actorId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID connId = UUID.randomUUID();

        CmsConnection conn = activeConnection(orgId, connId);
        when(connectionService.findScoped(orgId, connId)).thenReturn(conn);
        when(encryptionService.decrypt("enc")).thenReturn("secret");

        WpPost alreadyPublished = new WpPost(
                42L, "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "already-live", "publish", "https://example.com/already-live",
                new WpRenderedRawField("Live", "Live"),
                new WpRenderedRawField("<p>Body</p>", "<p>Body</p>"),
                new WpRenderedRawField("", ""),
                1L, 0L, List.of(), List.of());
        when(wordPressClient.getPost("https://example.com", "wpadmin", "secret", 42L))
                .thenReturn(alreadyPublished);

        assertThatThrownBy(() -> contentService.publishPost(actorId, orgId, connId, 42L))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("already published");
        verify(wordPressClient, never()).updatePost(anyString(), anyString(), anyString(), anyLong(), any());
    }

    @Test
    @DisplayName("records failure on timeout and succeeds on subsequent retry")
    void retryAfterTimeoutSucceeds() {
        UUID actorId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        UUID connId = UUID.randomUUID();

        CmsConnection conn = activeConnection(orgId, connId);
        when(connectionService.findScoped(orgId, connId)).thenReturn(conn);
        when(encryptionService.decrypt("enc")).thenReturn("secret");

        WpPost draft = new WpPost(
                55L, "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "retry-post", "draft", "https://example.com/?p=55",
                new WpRenderedRawField("Retry", "Retry"),
                new WpRenderedRawField("<p>Retry</p>", "<p>Retry</p>"),
                new WpRenderedRawField("", ""),
                1L, 0L, List.of(), List.of());
        WpPost published = new WpPost(
                55L, "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "2026-01-01T00:00:00", "2026-01-01T00:00:00",
                "retry-post", "publish", "https://example.com/retry-post",
                new WpRenderedRawField("Retry", "Retry"),
                new WpRenderedRawField("<p>Retry</p>", "<p>Retry</p>"),
                new WpRenderedRawField("", ""),
                1L, 0L, List.of(), List.of());

        when(wordPressClient.getPost("https://example.com", "wpadmin", "secret", 55L))
                .thenReturn(draft);
        when(wordPressClient.updatePost("https://example.com", "wpadmin", "secret", 55L, Map.of("status", "publish")))
                .thenThrow(new CmsProviderException(HttpStatus.GATEWAY_TIMEOUT, "CMS_REQUEST_TIMEOUT", "Timed out"))
                .thenReturn(published);

        assertThatThrownBy(() -> contentService.publishPost(actorId, orgId, connId, 55L))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_REQUEST_TIMEOUT"));
        verify(syncService).recordFailure(connId, orgId, actorId, CmsSyncOperation.PUBLISH_POST,
                CmsResourceType.POST, "55", "CMS_REQUEST_TIMEOUT", "Timed out");

        WordPressPostResponse retried = contentService.publishPost(actorId, orgId, connId, 55L);
        assertThat(retried.status()).isEqualTo("publish");
        verify(syncService).recordSuccess(connId, orgId, actorId, CmsSyncOperation.PUBLISH_POST,
                CmsResourceType.POST, "55");
    }

    private static CmsConnection activeConnection(UUID orgId, UUID connId) {
        CmsConnection conn = new CmsConnection();
        conn.setId(connId);
        conn.setOrganizationId(orgId);
        conn.setSiteUrl("https://example.com");
        conn.setUsername("wpadmin");
        conn.setConnectionStatus(CmsConnectionStatus.CONNECTED);
        conn.setEncryptedCredential("enc");
        return conn;
    }
}
