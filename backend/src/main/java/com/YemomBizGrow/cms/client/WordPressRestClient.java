package com.YemomBizGrow.cms.client;

import com.YemomBizGrow.cms.client.WordPressApiModels.WpErrorBody;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPage;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPagedList;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpPost;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpSiteIndex;
import com.YemomBizGrow.cms.client.WordPressApiModels.WpUser;
import com.YemomBizGrow.cms.config.WordPressProperties;
import com.YemomBizGrow.cms.exception.CmsProviderException;
import com.YemomBizGrow.cms.validation.WordPressUrlValidator;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SSRF-hardened WordPress REST API client with connection-time IP pinning.
 *
 * <p>Security properties:
 * <ul>
 *   <li>Validates every target URI and resolves IP via {@link WordPressUrlValidator} before connecting.</li>
 *   <li>Pins TCP socket to the validated IP address (prevents DNS rebinding / TOCTOU).</li>
 *   <li>Does not follow redirects automatically (prevents open-redirect SSRF).</li>
 *   <li>Enforces bounded connect/read timeouts and bounded response payload size.</li>
 *   <li>Requires JSON content-type for API responses.</li>
 *   <li>Never logs credentials or Authorization headers.</li>
 * </ul></p>
 */
@Component
public class WordPressRestClient {

    private static final Logger log = LoggerFactory.getLogger(WordPressRestClient.class);
    private static final String USER_AGENT = "YemomBizGrow-CMS/1.0";
    private static final int MAX_HEADER_COUNT = 64;
    private static final int MAX_LINE_BYTES = 8192;

    private final WordPressProperties properties;
    private final WordPressUrlValidator urlValidator;
    private final ObjectMapper objectMapper;

    public WordPressRestClient(WordPressProperties properties,
                               WordPressUrlValidator urlValidator,
                               ObjectMapper objectMapper) {
        this.properties = properties;
        this.urlValidator = urlValidator;
        this.objectMapper = objectMapper;
    }

    public WpSiteIndex fetchSiteIndex(String siteUrl) {
        HttpResult res = execute(siteUrl, "/wp-json/", "GET", null, null, null);
        return parseJson(res.body(), WpSiteIndex.class);
    }

    public WpUser fetchCurrentUser(String siteUrl, String username, String appPassword) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/users/me?context=edit", "GET", username, appPassword, null);
        return parseJson(res.body(), WpUser.class);
    }

    public WpPagedList<WpPost> listPosts(String siteUrl, String username, String appPassword,
                                         int page, int perPage, String search, String status,
                                         String orderBy, String order) {
        String query = buildListQuery(page, perPage, search, status, orderBy, order);
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/posts?" + query, "GET", username, appPassword, null);
        List<WpPost> items = parseJson(res.body(), new TypeReference<>() {});
        return new WpPagedList<>(items, parseLongHeader(res.headers(), "x-wp-total", items.size()),
                (int) parseLongHeader(res.headers(), "x-wp-totalpages", 1));
    }

    public WpPost getPost(String siteUrl, String username, String appPassword, long postId) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/posts/" + postId + "?context=edit",
                "GET", username, appPassword, null);
        return parseJson(res.body(), WpPost.class);
    }

    public WpPost createPost(String siteUrl, String username, String appPassword, Map<String, Object> payload) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/posts?context=edit",
                "POST", username, appPassword, payload);
        return parseJson(res.body(), WpPost.class);
    }

    public WpPost updatePost(String siteUrl, String username, String appPassword, long postId, Map<String, Object> payload) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/posts/" + postId + "?context=edit",
                "POST", username, appPassword, payload);
        return parseJson(res.body(), WpPost.class);
    }

    public void deletePost(String siteUrl, String username, String appPassword, long postId, boolean force) {
        String path = "/wp-json/wp/v2/posts/" + postId + (force ? "?force=true" : "");
        execute(siteUrl, path, "DELETE", username, appPassword, null);
    }

    public WpPagedList<WpPage> listPages(String siteUrl, String username, String appPassword,
                                         int page, int perPage, String search, String status,
                                         String orderBy, String order) {
        String query = buildListQuery(page, perPage, search, status, orderBy, order);
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/pages?" + query, "GET", username, appPassword, null);
        List<WpPage> items = parseJson(res.body(), new TypeReference<>() {});
        return new WpPagedList<>(items, parseLongHeader(res.headers(), "x-wp-total", items.size()),
                (int) parseLongHeader(res.headers(), "x-wp-totalpages", 1));
    }

    public WpPage getPage(String siteUrl, String username, String appPassword, long pageId) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/pages/" + pageId + "?context=edit",
                "GET", username, appPassword, null);
        return parseJson(res.body(), WpPage.class);
    }

    public WpPage createPage(String siteUrl, String username, String appPassword, Map<String, Object> payload) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/pages?context=edit",
                "POST", username, appPassword, payload);
        return parseJson(res.body(), WpPage.class);
    }

    public WpPage updatePage(String siteUrl, String username, String appPassword, long pageId, Map<String, Object> payload) {
        HttpResult res = execute(siteUrl, "/wp-json/wp/v2/pages/" + pageId + "?context=edit",
                "POST", username, appPassword, payload);
        return parseJson(res.body(), WpPage.class);
    }

    public void deletePage(String siteUrl, String username, String appPassword, long pageId, boolean force) {
        String path = "/wp-json/wp/v2/pages/" + pageId + (force ? "?force=true" : "");
        execute(siteUrl, path, "DELETE", username, appPassword, null);
    }

    private String buildListQuery(int page, int perPage, String search, String status, String orderBy, String order) {
        StringBuilder sb = new StringBuilder();
        sb.append("context=edit");
        sb.append("&page=").append(Math.max(1, page));
        sb.append("&per_page=").append(Math.min(100, Math.max(1, perPage)));
        if (search != null && !search.isBlank()) {
            sb.append("&search=").append(URLEncoder.encode(search.trim(), StandardCharsets.UTF_8));
        }
        if (status != null && !status.isBlank()) {
            sb.append("&status=").append(URLEncoder.encode(status.trim(), StandardCharsets.UTF_8));
        } else {
            sb.append("&status=publish,draft,pending,private,future");
        }
        if (orderBy != null && !orderBy.isBlank()) {
            sb.append("&orderby=").append(URLEncoder.encode(orderBy.trim(), StandardCharsets.UTF_8));
        }
        if (order != null && !order.isBlank()) {
            sb.append("&order=").append(URLEncoder.encode(order.trim(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private record HttpResult(int statusCode, Map<String, String> headers, String body) {
    }

    private HttpResult execute(String baseUrl, String wpPath, String method,
                               String username, String appPassword, Object bodyObj) {
        WordPressUrlValidator.ValidatedSiteUrl validated = urlValidator.validateAndNormalize(baseUrl);
        URI baseUri = validated.uri();
        String basePath = baseUri.getRawPath() == null ? "" : baseUri.getRawPath();
        String fullPath = basePath + wpPath;

        int port = baseUri.getPort() != -1 ? baseUri.getPort()
                : ("https".equalsIgnoreCase(baseUri.getScheme()) ? 443 : 80);
        boolean isHttps = "https".equalsIgnoreCase(baseUri.getScheme());
        String host = baseUri.getHost();
        InetAddress pinnedIp = validated.resolvedAddress();

        byte[] requestBytes = null;
        if (bodyObj != null) {
            try {
                requestBytes = objectMapper.writeValueAsBytes(bodyObj);
            } catch (Exception e) {
                throw new CmsProviderException(HttpStatus.BAD_REQUEST, "CMS_CONTENT_VALIDATION_FAILED",
                        "Unable to serialize WordPress request payload.");
            }
        }

        int connectTimeoutMs = Math.max(1000, properties.getConnectTimeoutSeconds() * 1000);
        int readTimeoutMs = Math.max(1000, properties.getReadTimeoutSeconds() * 1000);

        try (Socket rawSocket = new Socket()) {
            rawSocket.connect(new InetSocketAddress(pinnedIp, port), connectTimeoutMs);
            rawSocket.setSoTimeout(readTimeoutMs);

            Socket activeSocket = rawSocket;
            if (isHttps) {
                SSLSocketFactory sslFactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
                SSLSocket sslSocket = (SSLSocket) sslFactory.createSocket(rawSocket, host, port, true);
                SSLParameters params = sslSocket.getSSLParameters();
                params.setServerNames(List.of(new SNIHostName(host)));
                sslSocket.setSSLParameters(params);
                sslSocket.startHandshake();
                HostnameVerifier verifier = HttpsURLConnection.getDefaultHostnameVerifier();
                if (!verifier.verify(host, sslSocket.getSession())) {
                    throw new SSLPeerUnverifiedException("TLS hostname verification failed");
                }
                activeSocket = sslSocket;
            }

            StringBuilder req = new StringBuilder();
            req.append(method).append(' ').append(fullPath).append(" HTTP/1.1\r\n");
            req.append("Host: ").append(host).append(baseUri.getPort() != -1 ? ":" + baseUri.getPort() : "").append("\r\n");
            req.append("User-Agent: ").append(USER_AGENT).append("\r\n");
            req.append("Accept: application/json\r\n");
            req.append("Connection: close\r\n");

            if (username != null && appPassword != null) {
                String token = Base64.getEncoder().encodeToString(
                        (username + ":" + appPassword).getBytes(StandardCharsets.UTF_8));
                req.append("Authorization: Basic ").append(token).append("\r\n");
            }
            if (requestBytes != null) {
                req.append("Content-Type: application/json; charset=utf-8\r\n");
                req.append("Content-Length: ").append(requestBytes.length).append("\r\n");
            }
            req.append("\r\n");

            OutputStream out = activeSocket.getOutputStream();
            out.write(req.toString().getBytes(StandardCharsets.UTF_8));
            if (requestBytes != null) {
                out.write(requestBytes);
            }
            out.flush();

            BufferedInputStream in = new BufferedInputStream(activeSocket.getInputStream());
            String statusLine = readLine(in);
            if (statusLine == null || !statusLine.startsWith("HTTP/")) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress returned an invalid HTTP response.");
            }
            int statusCode = parseStatusCode(statusLine);
            Map<String, String> headers = readHeaders(in);
            String body = readBody(in, headers);

            if (statusCode >= 300 && statusCode < 400) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_CONNECTION_INVALID",
                        "WordPress site responded with an unexpected redirect. Use the canonical site URL.");
            }

            if (statusCode >= 400) {
                throw mapHttpError(statusCode, body);
            }

            String contentType = headers.getOrDefault("content-type", "");
            if (statusCode != 204 && !contentType.toLowerCase(Locale.ROOT).contains("json")) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress REST API did not return JSON. Verify that the REST API is enabled at this URL.");
            }

            return new HttpResult(statusCode, headers, body);
        } catch (CmsProviderException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            log.warn("WordPress request timed out for host={} path={}", host, wpPath);
            throw new CmsProviderException(HttpStatus.GATEWAY_TIMEOUT, "CMS_REQUEST_TIMEOUT",
                    "WordPress site timed out before responding.");
        } catch (javax.net.ssl.SSLException e) {
            log.warn("WordPress TLS validation failed for host={}: {}", host, e.getMessage());
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_CONNECTION_UNREACHABLE",
                    "Could not establish a trusted TLS connection to the WordPress site.");
        } catch (IOException e) {
            log.warn("WordPress network error for host={} path={}: {}", host, wpPath, e.getMessage());
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_CONNECTION_UNREACHABLE",
                    "Could not reach the WordPress site.");
        }
    }

    private CmsProviderException mapHttpError(int statusCode, String body) {
        WpErrorBody wpError = null;
        if (body != null && !body.isBlank()) {
            try {
                wpError = objectMapper.readValue(body, WpErrorBody.class);
            } catch (Exception ignored) {
                // Non-JSON error body from upstream web server / proxy
            }
        }
        String wpCode = wpError != null && wpError.code() != null ? wpError.code() : "";

        return switch (statusCode) {
            case 401 -> new CmsProviderException(HttpStatus.UNAUTHORIZED, "CMS_AUTHENTICATION_FAILED",
                    "WordPress rejected the username or Application Password.");
            case 403 -> new CmsProviderException(HttpStatus.FORBIDDEN, "CMS_PERMISSION_DENIED",
                    "This WordPress user does not have permission for the requested action"
                            + (wpCode.isEmpty() ? "." : " (" + wpCode + ")."));
            case 404 -> {
                if (wpCode.startsWith("rest_no_route")) {
                    yield new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                            "WordPress REST API endpoint was not found. Ensure permalinks and REST API are enabled.");
                }
                yield new CmsProviderException(HttpStatus.NOT_FOUND, "CMS_CONTENT_NOT_FOUND",
                        "The requested WordPress resource was not found.");
            }
            case 400, 422 -> new CmsProviderException(HttpStatus.UNPROCESSABLE_ENTITY, "CMS_CONTENT_VALIDATION_FAILED",
                    "WordPress rejected the submitted content parameters.");
            case 429 -> new CmsProviderException(HttpStatus.TOO_MANY_REQUESTS, "CMS_RATE_LIMITED",
                    "WordPress rate limit exceeded. Please wait before retrying.");
            default -> new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_PROVIDER_UNAVAILABLE",
                    "WordPress returned an unexpected error (HTTP " + statusCode + ").");
        };
    }

    private <T> T parseJson(String body, Class<T> type) {
        try {
            return objectMapper.readValue(body, type);
        } catch (Exception e) {
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                    "WordPress returned an unexpected JSON structure.");
        }
    }

    private <T> T parseJson(String body, TypeReference<T> typeRef) {
        try {
            return objectMapper.readValue(body, typeRef);
        } catch (Exception e) {
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                    "WordPress returned an unexpected JSON structure.");
        }
    }

    private long parseLongHeader(Map<String, String> headers, String name, long fallback) {
        String val = headers.get(name.toLowerCase(Locale.ROOT));
        if (val == null) return fallback;
        try {
            return Long.parseLong(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private int parseStatusCode(String statusLine) {
        String[] parts = statusLine.split(" ", 3);
        if (parts.length < 2) {
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                    "Invalid HTTP status line from WordPress.");
        }
        try {
            return Integer.parseInt(parts[1].trim());
        } catch (NumberFormatException e) {
            throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                    "Invalid HTTP status code from WordPress.");
        }
    }

    private Map<String, String> readHeaders(InputStream in) throws IOException {
        Map<String, String> headers = new HashMap<>();
        int count = 0;
        String line;
        while ((line = readLine(in)) != null && !line.isEmpty()) {
            if (++count > MAX_HEADER_COUNT) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress response exceeded maximum header count.");
            }
            int idx = line.indexOf(':');
            if (idx > 0) {
                headers.put(line.substring(0, idx).trim().toLowerCase(Locale.ROOT),
                        line.substring(idx + 1).trim());
            }
        }
        return headers;
    }

    private String readBody(InputStream in, Map<String, String> headers) throws IOException {
        int maxBytes = Math.max(1024, properties.getMaxResponseSizeBytes());
        String transferEncoding = headers.getOrDefault("transfer-encoding", "");
        if (transferEncoding.toLowerCase(Locale.ROOT).contains("chunked")) {
            return readChunkedBody(in, maxBytes);
        }
        String contentLengthHeader = headers.get("content-length");
        if (contentLengthHeader != null) {
            long declaredLen;
            try {
                declaredLen = Long.parseLong(contentLengthHeader.trim());
            } catch (NumberFormatException e) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress returned an invalid Content-Length header.");
            }
            if (declaredLen < 0 || declaredLen > maxBytes) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress response exceeded maximum allowed size.");
            }
            int len = (int) declaredLen;
            if (len == 0) {
                return "";
            }
            byte[] buf = new byte[len];
            int total = 0;
            while (total < len) {
                int r = in.read(buf, total, len - total);
                if (r == -1) break;
                total += r;
            }
            return new String(buf, 0, total, StandardCharsets.UTF_8);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int r;
        while ((r = in.read(buf)) != -1) {
            total += r;
            if (total > maxBytes) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress response exceeded maximum allowed size.");
            }
            out.write(buf, 0, r);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private String readChunkedBody(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int total = 0;
        while (true) {
            String sizeLine = readLine(in);
            if (sizeLine == null) break;
            int semi = sizeLine.indexOf(';');
            String hex = (semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim();
            if (hex.isEmpty()) continue;
            int chunkSize = Integer.parseInt(hex, 16);
            if (chunkSize == 0) {
                // Consume trailing headers
                while (true) {
                    String trailer = readLine(in);
                    if (trailer == null || trailer.isEmpty()) break;
                }
                break;
            }
            if (total + chunkSize > maxBytes) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress response exceeded maximum allowed size.");
            }
            byte[] buf = new byte[chunkSize];
            int read = 0;
            while (read < chunkSize) {
                int r = in.read(buf, read, chunkSize - read);
                if (r == -1) break;
                read += r;
            }
            out.write(buf, 0, read);
            total += read;
            readLine(in); // CRLF after chunk
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int prev = -1;
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                byte[] arr = buf.toByteArray();
                int len = (prev == '\r' && arr.length > 0) ? arr.length - 1 : arr.length;
                return new String(arr, 0, len, StandardCharsets.UTF_8);
            }
            if (buf.size() >= MAX_LINE_BYTES) {
                throw new CmsProviderException(HttpStatus.BAD_GATEWAY, "CMS_UNSUPPORTED_RESPONSE",
                        "WordPress response header line exceeded maximum length.");
            }
            buf.write(b);
            prev = b;
        }
        return buf.size() == 0 ? null : buf.toString(StandardCharsets.UTF_8);
    }
}
