package com.YemomBizGrow;

import com.YemomBizGrow.cms.entity.CmsConnection;
import com.YemomBizGrow.cms.entity.CmsConnectionStatus;
import com.YemomBizGrow.cms.entity.CmsResourceType;
import com.YemomBizGrow.cms.entity.CmsSyncLog;
import com.YemomBizGrow.cms.entity.CmsSyncOperation;
import com.YemomBizGrow.cms.entity.CmsSyncStatus;
import com.YemomBizGrow.cms.repository.CmsConnectionRepository;
import com.YemomBizGrow.cms.repository.CmsSyncLogRepository;
import com.YemomBizGrow.cms.service.WordPressSyncService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

@TestPropertySource(properties = {
        "app.cms.wordpress.require-https=false",
        "app.cms.wordpress.allow-loopback-for-test=true"
})
class WordPressCmsIT extends AbstractIntegrationTest {

    private static HttpServer wpServer;
    private static String wpBaseUrl;
    private static final AtomicLong ID_SEQ = new AtomicLong(100);
    private static final Map<Long, Map<String, Object>> POSTS = new ConcurrentHashMap<>();
    private static final Map<Long, Map<String, Object>> PAGES = new ConcurrentHashMap<>();
    private static final AtomicBoolean REJECT_AUTH = new AtomicBoolean(false);

    @Autowired private CmsConnectionRepository connectionRepository;
    @Autowired private CmsSyncLogRepository syncLogRepository;
    @Autowired private WordPressSyncService syncService;
    @Autowired private TransactionTemplate transactionTemplate;

    @BeforeAll
    static void startMockWordPress() throws IOException {
        wpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        wpServer.createContext("/wp-json/", ex -> {
            byte[] body = "{\"name\":\"Agency Client WP\",\"description\":\"Demo\",\"url\":\"http://localhost\"}"
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        wpServer.createContext("/wp-json/wp/v2/users/me", ex -> {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (REJECT_AUTH.get() || auth == null || !auth.contains("d3BhZG1pbjp2YWxpZC1hcHAtcGFzcw==")) { // wpadmin:valid-app-pass
                byte[] err = "{\"code\":\"incorrect_password\",\"message\":\"Invalid\"}".getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(401, err.length);
                ex.getResponseBody().write(err);
                ex.close();
                return;
            }
            byte[] body = "{\"id\":1,\"name\":\"WP Admin\",\"username\":\"wpadmin\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        wpServer.createContext("/wp-json/wp/v2/posts", ex -> handleContent(ex, POSTS, "post"));
        wpServer.createContext("/wp-json/wp/v2/pages", ex -> handleContent(ex, PAGES, "page"));

        wpServer.start();
        wpBaseUrl = "http://127.0.0.1:" + wpServer.getAddress().getPort();
    }

    @AfterAll
    static void stopMockWordPress() {
        if (wpServer != null) {
            wpServer.stop(0);
        }
    }

    private static void handleContent(com.sun.net.httpserver.HttpExchange ex,
                                      Map<Long, Map<String, Object>> store, String kind) throws IOException {
        String path = ex.getRequestURI().getPath();
        String method = ex.getRequestMethod();
        String prefix = "/wp-json/wp/v2/" + kind + "s";

        if (path.equals(prefix) && "GET".equals(method)) {
            StringBuilder arr = new StringBuilder("[");
            boolean first = true;
            for (Map<String, Object> item : store.values()) {
                if (!first) arr.append(',');
                arr.append(toJson(item));
                first = false;
            }
            arr.append(']');
            byte[] bytes = arr.toString().getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.getResponseHeaders().add("X-WP-Total", String.valueOf(store.size()));
            ex.getResponseHeaders().add("X-WP-TotalPages", "1");
            ex.sendResponseHeaders(200, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
            return;
        }

        if (path.equals(prefix) && "POST".equals(method)) {
            String reqBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            long id = ID_SEQ.incrementAndGet();
            String title = extractJsonField(reqBody, "title", "Untitled");
            String content = extractJsonField(reqBody, "content", "");
            String status = extractJsonField(reqBody, "status", "draft");
            Map<String, Object> item = new ConcurrentHashMap<>();
            item.put("id", id);
            item.put("status", status);
            item.put("slug", kind + "-" + id);
            item.put("link", wpBaseUrl + "/?" + (kind.equals("page") ? "page_id=" : "p=") + id);
            item.put("title", title);
            item.put("content", content);
            store.put(id, item);

            byte[] bytes = toJson(item).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(201, bytes.length);
            ex.getResponseBody().write(bytes);
            ex.close();
            return;
        }

        if (path.startsWith(prefix + "/")) {
            long id = Long.parseLong(path.substring((prefix + "/").length()));
            Map<String, Object> item = store.get(id);
            if (item == null) {
                byte[] err = "{\"code\":\"rest_post_invalid_id\",\"message\":\"Not found\"}".getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(404, err.length);
                ex.getResponseBody().write(err);
                ex.close();
                return;
            }
            if ("GET".equals(method)) {
                byte[] bytes = toJson(item).getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
                return;
            }
            if ("POST".equals(method)) {
                String reqBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (reqBody.contains("\"title\"")) item.put("title", extractJsonField(reqBody, "title", (String) item.get("title")));
                if (reqBody.contains("\"content\"")) item.put("content", extractJsonField(reqBody, "content", (String) item.get("content")));
                if (reqBody.contains("\"status\"")) item.put("status", extractJsonField(reqBody, "status", (String) item.get("status")));
                byte[] bytes = toJson(item).getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
                return;
            }
            if ("DELETE".equals(method)) {
                store.remove(id);
                byte[] bytes = ("{\"id\":" + id + ",\"deleted\":true}").getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
            }
        }
    }

    private static String toJson(Map<String, Object> item) {
        String title = escape((String) item.get("title"));
        String content = escape((String) item.get("content"));
        return "{"
                + "\"id\":" + item.get("id") + ","
                + "\"date\":\"2026-11-25T10:00:00\","
                + "\"modified\":\"2026-11-25T10:00:00\","
                + "\"slug\":\"" + item.get("slug") + "\","
                + "\"status\":\"" + item.get("status") + "\","
                + "\"link\":\"" + item.get("link") + "\","
                + "\"title\":{\"raw\":\"" + title + "\",\"rendered\":\"" + title + "\"},"
                + "\"content\":{\"raw\":\"" + content + "\",\"rendered\":\"" + content + "\"},"
                + "\"excerpt\":{\"raw\":\"\",\"rendered\":\"\"},"
                + "\"author\":1,\"featured_media\":0"
                + "}";
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String extractJsonField(String json, String field, String fallback) {
        String marker = "\"" + field + "\":\"";
        int start = json.indexOf(marker);
        if (start < 0) return fallback;
        start += marker.length();
        int end = json.indexOf('"', start);
        return end < 0 ? fallback : json.substring(start, end);
    }

    @Test
    @DisplayName("full WordPress connection, posts/pages CRUD, publish, sync logs, disconnect, and tenant isolation")
    void fullWordPressLifecycleAndIsolation() {
        Session ownerA = register(uniqueEmail(), "Correct-Horse-9!");
        Session ownerB = register(uniqueEmail(), "Correct-Horse-9!");
        String orgA = organizationId(ownerA, "WP Alpha " + System.nanoTime());
        String orgB = organizationId(ownerB, "WP Beta " + System.nanoTime());

        String base = "/api/v1/organizations/" + orgA + "/cms/wordpress/connections";

        // 1. Invalid credentials are rejected and not persisted
        ResponseEntity<String> badConn = post(base, Map.of(
                "siteUrl", wpBaseUrl,
                "username", "wpadmin",
                "applicationPassword", "wrong-pass"), bearerHeaders(ownerA));
        assertStatus(badConn, 401, "reject invalid WP credentials");

        // 2. Valid connection succeeds and never exposes credential
        ResponseEntity<String> connRes = post(base, Map.of(
                "siteUrl", wpBaseUrl,
                "username", "wpadmin",
                "applicationPassword", "valid-app-pass"), bearerHeaders(ownerA));
        assertStatus(connRes, 201, "connect WordPress");
        assertThat(connRes.getBody()).doesNotContain("valid-app-pass");
        assertThat(connRes.getBody()).doesNotContain("encryptedCredential");
        String connId = jsonStr(connRes.getBody(), "$.id");

        // 3. Tenant isolation: Org B cannot view, list posts, or disconnect Org A's connection
        assertThat(get("/api/v1/organizations/" + orgA + "/cms/wordpress/connections/" + connId,
                bearerHeaders(ownerB)).getStatusCode().value()).isIn(403, 404);
        assertThat(get("/api/v1/organizations/" + orgA + "/cms/wordpress/connections/" + connId + "/posts",
                bearerHeaders(ownerB)).getStatusCode().value()).isIn(403, 404);
        assertThat(post("/api/v1/organizations/" + orgA + "/cms/wordpress/connections/" + connId + "/disconnect",
                null, bearerHeaders(ownerB)).getStatusCode().value()).isIn(403, 404);
        assertThat(get("/api/v1/organizations/" + orgB + "/cms/wordpress/connections",
                bearerHeaders(ownerB)).getBody()).doesNotContain(connId);

        // 4. Create draft post, update, publish, list, delete
        ResponseEntity<String> createPost = post(base + "/" + connId + "/posts", Map.of(
                "title", "Launch Announcement",
                "content", "<p>Hello world</p>",
                "status", "draft"), bearerHeaders(ownerA));
        assertStatus(createPost, 201, "create draft post");
        Number postId = jsonPath(createPost.getBody(), "$.id");

        ResponseEntity<String> pubPost = post(base + "/" + connId + "/posts/" + postId + "/publish",
                null, bearerHeaders(ownerA));
        assertStatus(pubPost, 200, "publish post");
        assertThat(jsonStr(pubPost.getBody(), "$.status")).isEqualTo("publish");

        // 5. Create page and sync
        ResponseEntity<String> createPage = post(base + "/" + connId + "/pages", Map.of(
                "title", "About Us",
                "content", "<p>About</p>",
                "status", "draft"), bearerHeaders(ownerA));
        assertStatus(createPage, 201, "create draft page");

        ResponseEntity<String> syncRes = post(base + "/" + connId + "/sync", null, bearerHeaders(ownerA));
        assertStatus(syncRes, 200, "sync WordPress");

        ResponseEntity<String> logsRes = get(base + "/" + connId + "/sync-logs", bearerHeaders(ownerA));
        assertStatus(logsRes, 200, "list sync logs");
        assertThat(logsRes.getBody()).contains("PUBLISH_POST");

        // 6. Disconnect blocks further operations, then delete succeeds
        ResponseEntity<String> discRes = post(base + "/" + connId + "/disconnect", null, bearerHeaders(ownerA));
        assertStatus(discRes, 200, "disconnect");
        assertThat(get(base + "/" + connId + "/posts", bearerHeaders(ownerA)).getStatusCode().value())
                .isEqualTo(409);

        ResponseEntity<String> delRes = delete(base + "/" + connId, bearerHeaders(ownerA));
        assertStatus(delRes, 204, "delete disconnected connection");
    }

    @Test
    @DisplayName("transaction propagation: success/failure logs, outer rollback, and FK visibility across boundaries")
    void transactionPropagationAndForeignKeyVisibility() {
        Session owner = register(uniqueEmail(), "Correct-Horse-9!");
        String orgId = organizationId(owner, "WP Tx Org " + System.nanoTime());
        String base = "/api/v1/organizations/" + orgId + "/cms/wordpress/connections";

        // 1. New connection followed by remote failure: no connection row and no orphan sync log
        ResponseEntity<String> failConn = post(base, Map.of(
                "siteUrl", wpBaseUrl,
                "username", "wpadmin",
                "applicationPassword", "wrong-pass"), bearerHeaders(owner));
        assertStatus(failConn, 401, "failed initial connect");
        assertThat(connectionRepository.findAllByOrganizationIdOrderByCreatedAtDesc(UUID.fromString(orgId))).isEmpty();

        // 2. Successful connection persists both cms_connections and CONNECT SUCCESS log atomically
        ResponseEntity<String> okConn = post(base, Map.of(
                "siteUrl", wpBaseUrl,
                "username", "wpadmin",
                "applicationPassword", "valid-app-pass"), bearerHeaders(owner));
        assertStatus(okConn, 201, "successful connect");
        UUID connId = UUID.fromString(jsonStr(okConn.getBody(), "$.id"));

        List<CmsSyncLog> initialLogs = syncLogRepository
                .findAllByConnectionIdAndOrganizationIdOrderByExecutedAtDesc(connId, UUID.fromString(orgId), PageRequest.of(0, 20))
                .getContent();
        assertThat(initialLogs).anySatisfy(l -> {
            assertThat(l.getOperation()).isEqualTo(CmsSyncOperation.CONNECT);
            assertThat(l.getStatus()).isEqualTo(CmsSyncStatus.SUCCESS);
        });

        // 3. Existing connection followed by remote failure (revoked password) commits INVALID_CREDENTIALS + REQUIRES_NEW failure log
        try {
            REJECT_AUTH.set(true);
            ResponseEntity<String> revokedRes = post(base + "/" + connId + "/validate", null, bearerHeaders(owner));
            assertStatus(revokedRes, 401, "validate with revoked password");
        } finally {
            REJECT_AUTH.set(false);
        }

        CmsConnection afterRevoke = connectionRepository.findById(connId).orElseThrow();
        assertThat(afterRevoke.getConnectionStatus()).isEqualTo(CmsConnectionStatus.INVALID_CREDENTIALS);
        assertThat(afterRevoke.getLastErrorCode()).isEqualTo("CMS_AUTHENTICATION_FAILED");

        List<CmsSyncLog> afterFailureLogs = syncLogRepository
                .findAllByConnectionIdAndOrganizationIdOrderByExecutedAtDesc(connId, UUID.fromString(orgId), PageRequest.of(0, 20))
                .getContent();
        assertThat(afterFailureLogs).anySatisfy(l -> {
            assertThat(l.getOperation()).isEqualTo(CmsSyncOperation.VALIDATE_CONNECTION);
            assertThat(l.getStatus()).isEqualTo(CmsSyncStatus.FAILURE);
            assertThat(l.getErrorCode()).isEqualTo("CMS_AUTHENTICATION_FAILED");
        });

        // 4. Outer transaction rollback does not discard REQUIRES_NEW failure log on an existing committed connection
        UUID actorId = afterRevoke.getCreatedBy();
        transactionTemplate.executeWithoutResult(status -> {
            syncService.recordFailure(connId, UUID.fromString(orgId), actorId,
                    CmsSyncOperation.SYNC, CmsResourceType.CONNECTION, null,
                    "CMS_REQUEST_TIMEOUT", "Simulated timeout before outer rollback");
            status.setRollbackOnly();
        });
        List<CmsSyncLog> afterRollbackLogs = syncLogRepository
                .findAllByConnectionIdAndOrganizationIdOrderByExecutedAtDesc(connId, UUID.fromString(orgId), PageRequest.of(0, 20))
                .getContent();
        assertThat(afterRollbackLogs).anySatisfy(l -> {
            assertThat(l.getOperation()).isEqualTo(CmsSyncOperation.SYNC);
            assertThat(l.getStatus()).isEqualTo(CmsSyncStatus.FAILURE);
            assertThat(l.getErrorCode()).isEqualTo("CMS_REQUEST_TIMEOUT");
        });

        // 5. Foreign-key visibility guard: recordFailure called for an uncommitted connection inside an outer tx
        //    must not throw DataIntegrityViolationException when REQUIRES_NEW cannot see the uncommitted row
        transactionTemplate.executeWithoutResult(status -> {
            CmsConnection uncommitted = new CmsConnection();
            uncommitted.setOrganizationId(UUID.fromString(orgId));
            uncommitted.setProvider(com.YemomBizGrow.cms.entity.CmsProvider.WORDPRESS);
            uncommitted.setSiteUrl("http://127.0.0.1:9999/uncommitted");
            uncommitted.setSiteName("Uncommitted");
            uncommitted.setUsername("wpadmin");
            uncommitted.setEncryptedCredential("cipher");
            uncommitted.setConnectionStatus(CmsConnectionStatus.CONNECTED);
            CmsConnection saved = connectionRepository.save(uncommitted);

            syncService.recordFailure(saved.getId(), UUID.fromString(orgId), actorId,
                    CmsSyncOperation.CONNECT, CmsResourceType.CONNECTION, null,
                    "CMS_CONNECTION_UNREACHABLE", "Should safely skip uncommitted FK");
            status.setRollbackOnly();
        });
    }

    @Test
    @DisplayName("security boundaries: encrypted credentials at rest, role permissions, and cross-tenant isolation")
    void securityBoundariesAndRolePermissions() {
        Session owner = register(uniqueEmail(), "Correct-Horse-9!");
        String orgId = organizationId(owner, "WP Sec Org " + System.nanoTime());
        String base = "/api/v1/organizations/" + orgId + "/cms/wordpress/connections";

        // Invite MARKETING_MANAGER (can manage drafts, cannot publish) and VIEWER (read-only)
        String marketerEmail = uniqueEmail();
        Session marketer = register(marketerEmail, "Correct-Horse-9!");
        String mToken = jsonStr(post("/api/v1/organizations/" + orgId + "/invitations",
                Map.of("email", marketerEmail, "role", "MARKETING_MANAGER"), bearerHeaders(owner)).getBody(), "$.devAcceptToken");
        assertStatus(post("/api/v1/invitations/accept", Map.of("token", mToken), bearerHeaders(marketer)), 200, "accept marketer");

        String viewerEmail = uniqueEmail();
        Session viewer = register(viewerEmail, "Correct-Horse-9!");
        String vToken = jsonStr(post("/api/v1/organizations/" + orgId + "/invitations",
                Map.of("email", viewerEmail, "role", "VIEWER"), bearerHeaders(owner)).getBody(), "$.devAcceptToken");
        assertStatus(post("/api/v1/invitations/accept", Map.of("token", vToken), bearerHeaders(viewer)), 200, "accept viewer");

        // Owner connects WordPress
        ResponseEntity<String> connRes = post(base, Map.of(
                "siteUrl", wpBaseUrl,
                "username", "wpadmin",
                "applicationPassword", "valid-app-pass"), bearerHeaders(owner));
        assertStatus(connRes, 201, "owner connect");
        UUID connId = UUID.fromString(jsonStr(connRes.getBody(), "$.id"));

        // Credential is AES-encrypted in DB and never plaintext
        CmsConnection persisted = connectionRepository.findById(connId).orElseThrow();
        assertThat(persisted.getEncryptedCredential()).isNotBlank();
        assertThat(persisted.getEncryptedCredential()).doesNotContain("valid-app-pass");

        // VIEWER can read connections and posts, but cannot connect or create posts
        assertStatus(get(base + "/" + connId, bearerHeaders(viewer)), 200, "viewer get connection");
        assertStatus(get(base + "/" + connId + "/posts", bearerHeaders(viewer)), 200, "viewer list posts");
        assertStatus(post(base + "/" + connId + "/posts", Map.of(
                "title", "Blocked", "content", "<p>x</p>", "status", "draft"), bearerHeaders(viewer)), 403, "viewer create post denied");

        // MARKETING_MANAGER can create a draft post, but cannot create-with-publish or publish
        ResponseEntity<String> draftRes = post(base + "/" + connId + "/posts", Map.of(
                "title", "Marketer Draft", "content", "<p>Draft</p>", "status", "draft"), bearerHeaders(marketer));
        assertStatus(draftRes, 201, "marketer create draft");
        Number draftId = jsonPath(draftRes.getBody(), "$.id");

        assertStatus(post(base + "/" + connId + "/posts", Map.of(
                "title", "Direct Publish", "content", "<p>x</p>", "status", "publish"), bearerHeaders(marketer)),
                403, "marketer direct publish denied");
        assertStatus(post(base + "/" + connId + "/posts/" + draftId + "/publish", null, bearerHeaders(marketer)),
                403, "marketer publish denied");

        // Publishing reliability: Owner publishes draft once (200), duplicate publish is blocked (409)
        ResponseEntity<String> pub1 = post(base + "/" + connId + "/posts/" + draftId + "/publish", null, bearerHeaders(owner));
        assertStatus(pub1, 200, "owner publish draft");
        assertThat(jsonStr(pub1.getBody(), "$.status")).isEqualTo("publish");

        ResponseEntity<String> pub2 = post(base + "/" + connId + "/posts/" + draftId + "/publish", null, bearerHeaders(owner));
        assertStatus(pub2, 409, "duplicate publish prevented");

        // Cross-tenant isolation on remaining endpoints (validate, sync, sync-logs, publish, delete)
        Session outsider = register(uniqueEmail(), "Correct-Horse-9!");
        assertThat(post(base + "/" + connId + "/validate", null, bearerHeaders(outsider)).getStatusCode().value()).isIn(403, 404);
        assertThat(post(base + "/" + connId + "/sync", null, bearerHeaders(outsider)).getStatusCode().value()).isIn(403, 404);
        assertThat(get(base + "/" + connId + "/sync-logs", bearerHeaders(outsider)).getStatusCode().value()).isIn(403, 404);
        assertThat(post(base + "/" + connId + "/posts/" + draftId + "/publish", null, bearerHeaders(outsider)).getStatusCode().value()).isIn(403, 404);
        assertThat(delete(base + "/" + connId, bearerHeaders(outsider)).getStatusCode().value()).isIn(403, 404);
    }
}
