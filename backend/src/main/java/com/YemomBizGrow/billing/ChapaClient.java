package com.YemomBizGrow.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Component
public class ChapaClient {

    private static final Logger log = LoggerFactory.getLogger(ChapaClient.class);
    private static final String CHAPA_BASE_URL = "https://api.chapa.co/v1";

    private final String secretKey;
    private final String webhookSecret;
    private final boolean isProduction;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public ChapaClient(
            @Value("${bizgrow.billing.chapa.secret-key:}") String secretKey,
            @Value("${bizgrow.billing.chapa.webhook-secret:}") String webhookSecret,
            Environment environment,
            ObjectMapper objectMapper
    ) {
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        String[] active = environment.getActiveProfiles();
        String[] profiles = active.length > 0 ? active : environment.getDefaultProfiles();
        this.isProduction = Arrays.stream(profiles)
                .map(p -> p.toLowerCase(Locale.ROOT))
                .noneMatch(p -> p.equals("dev") || p.equals("test") || p.equals("local"));
    }

    /** Transient HTTP statuses (not definitive payment failure). */
    static boolean isTransientHttp(int status) {
        return status == 408 || status == 429 || status >= 500;
    }

    public boolean isLiveConfigured() {
        return !secretKey.isBlank() && !secretKey.equalsIgnoreCase("mock") && !secretKey.equalsIgnoreCase("test");
    }

    /**
     * Initializes a transaction with Chapa or returns a simulated sandbox checkout URL in dev/test only.
     */
    public ChapaInitializeResult initialize(
            BigDecimal amount,
            String currency,
            String email,
            String firstName,
            String lastName,
            String txRef,
            String callbackUrl,
            String returnUrl,
            String title,
            String description
    ) {
        if (!isLiveConfigured()) {
            if (isProduction) {
                log.error("Refusing simulated payment initialization in production profile: Chapa secret key missing.");
                return new ChapaInitializeResult(false, null, txRef, "Chapa credentials are not configured in production.");
            }
            log.info("Chapa secret key not configured or set to mock in dev/test. Returning sandbox checkout URL for txRef: {}", txRef);
            String mockCheckoutUrl = (returnUrl != null && !returnUrl.isBlank())
                    ? returnUrl + (returnUrl.contains("?") ? "&" : "?") + "tx_ref=" + txRef + "&status=success"
                    : "/workspace/billing?tx_ref=" + txRef + "&status=success";
            return new ChapaInitializeResult(true, mockCheckoutUrl, txRef, "Sandbox checkout initialized");
        }

        try {
            Map<String, Object> body = new HashMap<>();
            body.put("amount", amount.toPlainString());
            body.put("currency", currency != null ? currency : "ETB");
            body.put("email", email);
            body.put("first_name", firstName != null ? firstName : "Customer");
            body.put("last_name", lastName != null ? lastName : "");
            body.put("tx_ref", txRef);
            if (callbackUrl != null) body.put("callback_url", callbackUrl);
            if (returnUrl != null) body.put("return_url", returnUrl);
            body.put("customization[title]", title != null ? title : "YemomBizGrow Subscription");
            body.put("customization[description]", description != null ? description : "Payment for YemomBizGrow SaaS Plan");

            String jsonPayload = objectMapper.writeValueAsString(body);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(CHAPA_BASE_URL + "/transaction/initialize"))
                    .header("Authorization", "Bearer " + secretKey)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                String status = root.path("status").asText("");
                if ("success".equalsIgnoreCase(status)) {
                    String checkoutUrl = root.path("data").path("checkout_url").asText("");
                    return new ChapaInitializeResult(true, checkoutUrl, txRef, "Payment initialized successfully");
                }
            }

            log.error("Chapa initialize failed: status={}, body={}", response.statusCode(), response.body());
            return new ChapaInitializeResult(false, null, txRef, "Chapa initialize error: HTTP " + response.statusCode());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Chapa initialize interrupted for txRef: {}", txRef, e);
            return new ChapaInitializeResult(false, null, txRef, "Network error communicating with Chapa: " + e.getMessage());
        } catch (IOException e) {
            // ordinary IOException: do NOT restore interrupt flag
            log.error("Chapa network exception during initialize for txRef: {}", txRef, e);
            return new ChapaInitializeResult(false, null, txRef, "Network error communicating with Chapa: " + e.getMessage());
        }
    }

    /**
     * Verifies a transaction status with Chapa server-side.
     */
    public ChapaVerifyResult verify(String txRef) {
        if (!isLiveConfigured()) {
            if (isProduction) {
                log.error("Refusing simulated transaction verification in production profile: Chapa secret key missing.");
                return new ChapaVerifyResult(false, "failed", txRef, null, BigDecimal.ZERO, "ETB", "Chapa credentials missing in production.");
            }
            log.info("Chapa live credentials not active in dev/test; sandbox verification succeeded for txRef: {}", txRef);
            return new ChapaVerifyResult(true, "success", txRef, "MOCK_CHAPA_" + txRef, null, "ETB", "Sandbox verified");
        }

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(CHAPA_BASE_URL + "/transaction/verify/" + txRef))
                    .header("Authorization", "Bearer " + secretKey)
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode root = objectMapper.readTree(response.body());
                String status = root.path("status").asText("");
                JsonNode data = root.path("data");
                String txStatus = data.path("status").asText("");

                if ("success".equalsIgnoreCase(status) && "success".equalsIgnoreCase(txStatus)) {
                    String providerTxRef = data.has("tx_ref") && !data.path("tx_ref").isNull()
                            ? data.path("tx_ref").asText("").trim()
                            : "";
                    String chapaRef = data.has("reference") && !data.path("reference").isNull()
                            ? data.path("reference").asText("").trim()
                            : "";

                    if (providerTxRef.isBlank() || chapaRef.isBlank()) {
                        log.warn("Chapa verify response missing provider tx_ref or reference: tx_ref={}, reference={}", providerTxRef, chapaRef);
                        return new ChapaVerifyResult(false, "invalid_provider_data", providerTxRef.isBlank() ? null : providerTxRef, chapaRef.isBlank() ? null : chapaRef, null, null, "Provider response missing valid transaction reference identity");
                    }
                    BigDecimal amount = null;
                    if (data.has("amount") && !data.path("amount").isNull() && !data.path("amount").asText().isBlank()) {
                        try {
                            amount = new BigDecimal(data.path("amount").asText().trim());
                        } catch (Exception e) {
                            log.warn("Chapa verify response has unparseable amount: {}", data.path("amount").asText());
                        }
                    }
                    String currency = (data.has("currency") && !data.path("currency").isNull() && !data.path("currency").asText().isBlank())
                            ? data.path("currency").asText().trim()
                            : null;

                    if (amount == null || currency == null) {
                        log.warn("Chapa verify response missing valid amount or currency: amount={}, currency={}", amount, currency);
                        return new ChapaVerifyResult(false, "invalid_provider_data", txRef, chapaRef, amount, currency, "Provider response missing valid amount or currency");
                    }

                    return new ChapaVerifyResult(true, "success", providerTxRef, chapaRef, amount, currency, "Transaction verified successfully");
                } else {
                    return new ChapaVerifyResult(false, txStatus.isBlank() ? "failed" : txStatus, txRef, null, null, null, "Transaction not successful");
                }
            }

            log.warn("Chapa verify returned HTTP {}: {}", response.statusCode(), response.body());
            return new ChapaVerifyResult(false, isTransientHttp(response.statusCode()) ? "transient" : "failed", txRef, null, null, null, "Verification failed with status " + response.statusCode(), isTransientHttp(response.statusCode()));

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Chapa verify interrupted for txRef: {}", txRef, e);
            return new ChapaVerifyResult(false, "transient", txRef, null, null, null, "Verification exception: " + e.getMessage(), true);
        } catch (IOException e) {
            // ordinary IOException: do NOT restore interrupt flag
            log.error("Chapa verify exception for txRef: {}", txRef, e);
            return new ChapaVerifyResult(false, "transient", txRef, null, null, null, "Verification exception: " + e.getMessage(), true);
        }
    }

    /**
     * Validates webhook signature using timing-safe comparison.
     * Supports both direct secret hash match and HMAC-SHA256 signature match.
     * Fails closed if secret or signature is missing.
     */
    public boolean validateWebhookSignature(String signatureHeader, String rawPayload) {
        if (webhookSecret.isBlank() || signatureHeader == null || signatureHeader.isBlank()) {
            log.warn("Webhook signature validation failed: missing secret or signature header.");
            return false;
        }

        if (rawPayload == null) {
            log.warn("Webhook signature validation failed: raw payload is null.");
            return false;
        }

        byte[] secretBytes = webhookSecret.getBytes(StandardCharsets.UTF_8);

        // Strict HMAC-SHA256 signature check of raw payload using timing-safe comparison
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] hash = mac.doFinal(rawPayload.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            byte[] sigBytes = signatureHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            byte[] expectedHmacBytes = hex.toString().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
            return MessageDigest.isEqual(sigBytes, expectedHmacBytes);
        } catch (Exception e) {
            log.error("Failed to compute HMAC-SHA256 webhook signature", e);
            return false;
        }
    }

    public record ChapaInitializeResult(boolean success, String checkoutUrl, String txRef, String message) {}
    public record ChapaVerifyResult(boolean success, String status, String txRef, String chapaTransactionId, BigDecimal amount, String currency, String message, boolean transientFailure) {
        /** Backwards-compatible 7-arg constructor: transientFailure=false. */
        public ChapaVerifyResult(boolean success, String status, String txRef, String chapaTransactionId, BigDecimal amount, String currency, String message) {
            this(success, status, txRef, chapaTransactionId, amount, currency, message, false);
        }
    }
}
