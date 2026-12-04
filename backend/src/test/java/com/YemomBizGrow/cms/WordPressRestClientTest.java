package com.YemomBizGrow.cms;

import com.YemomBizGrow.cms.client.WordPressApiModels.WpPage;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPagedList;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPost;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpSiteIndex;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpUser;
import com.YemomBizGrow.cms.client.WordPressRestClient;
import com.YemomBizGrow.cms.config.WordPressProperties;
import com.YemomBizGrow.cms.exception.CmsProviderException;
import com.YemomBizGrow.cms.validation.WordPressUrlValidator;
import com.YemomBizGrow.seo.crawler.SsrfProtectionService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WordPressRestClientTest {

    private HttpServer server;
    private String baseUrl;
    private WordPressProperties properties;
    private WordPressRestClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        properties = new WordPressProperties();
        properties.setRequireHttps(false);
        properties.setAllowLoopbackForTest(true);
        properties.setConnectTimeoutSeconds(2);
        properties.setReadTimeoutSeconds(2);
        properties.setMaxResponseSizeBytes(65536);

        WordPressUrlValidator validator = new WordPressUrlValidator(properties, new SsrfProtectionService());
        client = new WordPressRestClient(properties, validator, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("fetches site index and authenticated user with Basic Auth")
    void fetchesSiteAndUser() {
        AtomicReference<String> authHeader = new AtomicReference<>();
        server.createContext("/wp-json/", ex -> {
            byte[] body = "{\"name\":\"Test WP\",\"url\":\"http://localhost\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.createContext("/wp-json/wp/v2/users/me", ex -> {
            authHeader.set(ex.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"id\":7,\"name\":\"Admin User\",\"username\":\"wpadmin\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        WpSiteIndex index = client.fetchSiteIndex(baseUrl);
        assertThat(index.name()).isEqualTo("Test WP");

        WpUser user = client.fetchCurrentUser(baseUrl, "wpadmin", "app-pass-123");
        assertThat(user.id()).isEqualTo(7L);
        assertThat(user.name()).isEqualTo("Admin User");
        String expectedAuth = "Basic " + Base64.getEncoder().encodeToString("wpadmin:app-pass-123".getBytes(StandardCharsets.UTF_8));
        assertThat(authHeader.get()).isEqualTo(expectedAuth);
    }

    @Test
    @DisplayName("lists, creates, updates, and deletes posts and pages with pagination headers")
    void crudPostsAndPages() {
        server.createContext("/wp-json/wp/v2/posts", ex -> {
            String method = ex.getRequestMethod();
            byte[] body;
            int status = 200;
            if ("GET".equals(method) && ex.getRequestURI().getPath().endsWith("/posts")) {
                ex.getResponseHeaders().add("X-WP-Total", "24");
                ex.getResponseHeaders().add("X-WP-TotalPages", "3");
                body = "[{\"id\":10,\"status\":\"draft\",\"title\":{\"raw\":\"Hello\",\"rendered\":\"Hello\"},\"content\":{\"raw\":\"<p>Hi</p>\",\"rendered\":\"<p>Hi</p>\"}}]".getBytes(StandardCharsets.UTF_8);
            } else if ("POST".equals(method) && ex.getRequestURI().getPath().endsWith("/posts")) {
                status = 201;
                body = "{\"id\":11,\"status\":\"draft\",\"title\":{\"raw\":\"New Post\",\"rendered\":\"New Post\"},\"content\":{\"raw\":\"<p>Body</p>\",\"rendered\":\"<p>Body</p>\"}}".getBytes(StandardCharsets.UTF_8);
            } else if ("POST".equals(method) && ex.getRequestURI().getPath().endsWith("/posts/11")) {
                body = "{\"id\":11,\"status\":\"publish\",\"title\":{\"raw\":\"Updated\",\"rendered\":\"Updated\"},\"content\":{\"raw\":\"<p>Body</p>\",\"rendered\":\"<p>Body</p>\"}}".getBytes(StandardCharsets.UTF_8);
            } else {
                body = "{\"id\":11,\"deleted\":true}".getBytes(StandardCharsets.UTF_8);
            }
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        server.createContext("/wp-json/wp/v2/pages", ex -> {
            byte[] body = "[{\"id\":20,\"status\":\"publish\",\"parent\":0,\"title\":{\"raw\":\"About\",\"rendered\":\"About\"},\"content\":{\"raw\":\"<p>About</p>\",\"rendered\":\"<p>About</p>\"}}]".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("X-WP-Total", "1");
            ex.getResponseHeaders().add("X-WP-TotalPages", "1");
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        WpPagedList<WpPost> list = client.listPosts(baseUrl, "u", "p", 1, 10, "hello", "draft", "modified", "desc");
        assertThat(list.total()).isEqualTo(24L);
        assertThat(list.totalPages()).isEqualTo(3);
        assertThat(list.items()).hasSize(1);

        WpPost created = client.createPost(baseUrl, "u", "p", Map.of("title", "New Post", "content", "<p>Body</p>"));
        assertThat(created.id()).isEqualTo(11L);

        WpPost updated = client.updatePost(baseUrl, "u", "p", 11L, Map.of("status", "publish"));
        assertThat(updated.status()).isEqualTo("publish");

        client.deletePost(baseUrl, "u", "p", 11L, false);

        WpPagedList<WpPage> pages = client.listPages(baseUrl, "u", "p", 1, 10, null, null, null, null);
        assertThat(pages.items()).hasSize(1);
        assertThat(pages.items().get(0).title().raw()).isEqualTo("About");
    }

    @Test
    @DisplayName("maps WordPress HTTP errors, redirects, non-JSON, and oversized bodies to sanitized CmsProviderException")
    void mapsErrorsSafely() {
        server.createContext("/wp-json/wp/v2/users/me", ex -> {
            byte[] body = "{\"code\":\"incorrect_password\",\"message\":\"Secret leak\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(401, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        assertThatThrownBy(() -> client.fetchCurrentUser(baseUrl, "u", "bad"))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_AUTHENTICATION_FAILED"))
                .hasMessageNotContaining("Secret leak");

        server.createContext("/wp-json/wp/v2/posts/99", ex -> {
            byte[] body = "{\"code\":\"rest_forbidden\",\"message\":\"Cannot edit\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(403, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        assertThatThrownBy(() -> client.getPost(baseUrl, "u", "p", 99L))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_PERMISSION_DENIED"));

        server.createContext("/wp-json/", ex -> {
            byte[] body = "<html>Not JSON</html>".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        assertThatThrownBy(() -> client.fetchSiteIndex(baseUrl))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_UNSUPPORTED_RESPONSE"));
    }

    @Test
    @DisplayName("rejects HTTP redirects without following them (prevents open-redirect SSRF)")
    void rejectsRedirects() {
        server.createContext("/wp-json/", ex -> {
            ex.getResponseHeaders().add("Location", "http://169.254.169.254/latest/meta-data/");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });

        assertThatThrownBy(() -> client.fetchSiteIndex(baseUrl))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_CONNECTION_INVALID"));
    }

    @Test
    @DisplayName("enforces read timeout and maps SocketTimeoutException to CMS_REQUEST_TIMEOUT")
    void enforcesReadTimeout() {
        properties.setReadTimeoutSeconds(1);
        server.createContext("/wp-json/", ex -> {
            try {
                Thread.sleep(2200);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            byte[] body = "{\"name\":\"Late\"}".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        assertThatThrownBy(() -> client.fetchSiteIndex(baseUrl))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_REQUEST_TIMEOUT"));
    }

    @Test
    @DisplayName("rejects oversized responses exceeding maxResponseSizeBytes")
    void rejectsOversizedResponse() {
        properties.setMaxResponseSizeBytes(1024);
        server.createContext("/wp-json/", ex -> {
            byte[] body = ("{\"name\":\"" + "A".repeat(2048) + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });

        assertThatThrownBy(() -> client.fetchSiteIndex(baseUrl))
                .isInstanceOf(CmsProviderException.class)
                .satisfies(e -> assertThat(((CmsProviderException) e).getErrorCode()).isEqualTo("CMS_UNSUPPORTED_RESPONSE"));
    }
}
