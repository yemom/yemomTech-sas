package com.YemomBizGrow;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TrackingAndConversionIT extends AbstractIntegrationTest {

    @Test
    @DisplayName("GTM configuration CRUD, snippet generation, and tenant isolation")
    void gtmConfigurationLifecycleAndTenantIsolation() {
        Session ownerA = register("gtm-owner-a+" + UUID.randomUUID() + "@example.et", "StrongPass!123");
        ResponseEntity<String> orgAResp = post("/api/v1/organizations",
                Map.of("name", "GTM Org A", "industry", "RETAIL"), bearerHeaders(ownerA));
        assertStatus(orgAResp, 201, "create org A");
        String orgAId = jsonStr(orgAResp.getBody(), "$.id");

        Session ownerB = register("gtm-owner-b+" + UUID.randomUUID() + "@example.et", "StrongPass!123");
        ResponseEntity<String> orgBResp = post("/api/v1/organizations",
                Map.of("name", "GTM Org B", "industry", "RETAIL"), bearerHeaders(ownerB));
        assertStatus(orgBResp, 201, "create org B");
        String orgBId = jsonStr(orgBResp.getBody(), "$.id");

        // Create website in Org A
        ResponseEntity<String> siteResp = post("/api/v1/organizations/" + orgAId + "/websites",
                Map.of("name", "Main Site", "url", "https://example-et.com"), bearerHeaders(ownerA));
        assertStatus(siteResp, 201, "create website");
        String websiteId = jsonStr(siteResp.getBody(), "$.id");

        // Upsert GTM config in Org A
        ResponseEntity<String> gtmResp = put("/api/v1/organizations/" + orgAId + "/tracking/configurations",
                Map.of(
                        "websiteId", websiteId,
                        "containerId", "GTM-TEST999",
                        "environmentId", "env-2",
                        "authToken", "secret_env_token_123",
                        "consentRequired", true,
                        "consentConfiguration", Map.of("analytics", true, "marketing", false)
                ), bearerHeaders(ownerA));
        assertStatus(gtmResp, 200, "upsert GTM");
        String configId = jsonStr(gtmResp.getBody(), "$.id");
        assertThat(jsonStr(gtmResp.getBody(), "$.containerId")).isEqualTo("GTM-TEST999");
        assertThat(gtmResp.getBody()).doesNotContain("secret_env_token_123");

        // Snippets endpoint
        ResponseEntity<String> snippetResp = get(
                "/api/v1/organizations/" + orgAId + "/tracking/configurations/" + configId + "/snippets",
                bearerHeaders(ownerA));
        assertStatus(snippetResp, 200, "get snippets");
        assertThat(jsonStr(snippetResp.getBody(), "$.headSnippet")).contains("GTM-TEST999");
        assertThat(jsonStr(snippetResp.getBody(), "$.headSnippet")).contains("gtag('consent','default'");

        // Cross-tenant isolation: Owner B cannot access Org A's config (returns 404 to avoid leaking org existence)
        ResponseEntity<String> crossResp = get(
                "/api/v1/organizations/" + orgAId + "/tracking/configurations",
                bearerHeaders(ownerB));
        assertStatus(crossResp, 404, "cross-tenant GTM access denied");

        // Org B cannot link Org A's website
        ResponseEntity<String> crossWebsiteResp = put(
                "/api/v1/organizations/" + orgBId + "/tracking/configurations",
                Map.of("websiteId", websiteId, "containerId", "GTM-OTHER1"),
                bearerHeaders(ownerB));
        assertStatus(crossWebsiteResp, 404, "cross-tenant website rejected");
    }

    @Test
    @DisplayName("Public conversion ingestion, deduplication, campaign attribution, CRM lead creation, and funnel")
    void conversionPipelineEndToEnd() {
        Session owner = register("conv-owner+" + UUID.randomUUID() + "@example.et", "StrongPass!123");
        ResponseEntity<String> orgResp = post("/api/v1/organizations",
                Map.of("name", "Conversion Org", "industry", "SERVICES"), bearerHeaders(owner));
        assertStatus(orgResp, 201, "create org");
        String orgId = jsonStr(orgResp.getBody(), "$.id");

        ResponseEntity<String> siteResp = post("/api/v1/organizations/" + orgId + "/websites",
                Map.of("name", "Shop Site", "url", "https://shop.example.et"), bearerHeaders(owner));
        assertStatus(siteResp, 201, "create website");
        String websiteId = jsonStr(siteResp.getBody(), "$.id");

        ResponseEntity<String> campResp = post("/api/v1/organizations/" + orgId + "/campaigns",
                Map.of(
                        "name", "Addis Promo",
                        "objective", "LEAD_GENERATION",
                        "channel", "GOOGLE_ADS",
                        "budgetEtb", 10000,
                        "utmCampaign", "addis_promo_2026"
                ), bearerHeaders(owner));
        assertStatus(campResp, 201, "create campaign");
        String campaignId = jsonStr(campResp.getBody(), "$.id");

        // 1. Public PAGE_VIEW
        ResponseEntity<String> pvResp = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "pv-001",
                "websiteId", websiteId,
                "eventType", "PAGE_VIEW",
                "utmSource", "google",
                "utmMedium", "cpc",
                "utmCampaign", "addis_promo_2026",
                "clientId", "visitor-101"
        ), jsonHeaders());
        assertStatus(pvResp, 201, "public page view");

        // 2. Public FORM_SUBMIT with lead info -> creates CRM lead + links campaign
        ResponseEntity<String> formResp = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "form-001",
                "websiteId", websiteId,
                "eventType", "FORM_SUBMIT",
                "utmCampaign", "addis_promo_2026",
                "valueEtb", 2500.00,
                "clientId", "visitor-101",
                "leadFirstName", "Dawit",
                "leadEmail", "dawit@example.et",
                "leadPhoneNumber", "0911223344",
                "metadata", Map.of("form", "contact", "password", "must_not_store")
        ), jsonHeaders());
        assertStatus(formResp, 201, "public form submit");
        assertThat(jsonStr(formResp.getBody(), "$.campaignId")).isEqualTo(campaignId);
        assertThat(jsonStr(formResp.getBody(), "$.leadId")).isNotBlank();
        assertThat((Boolean) jsonPath(formResp.getBody(), "$.deduplicated")).isFalse();

        // 3. Duplicate eventId returns 200 OK with deduplicated=true
        ResponseEntity<String> dupResp = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "form-001",
                "websiteId", websiteId,
                "eventType", "FORM_SUBMIT"
        ), jsonHeaders());
        assertStatus(dupResp, 200, "duplicate event deduplicated");
        assertThat((Boolean) jsonPath(dupResp.getBody(), "$.deduplicated")).isTrue();

        // 4. Summary & Funnel endpoints reflect exact counts
        ResponseEntity<String> summaryResp = get(
                "/api/v1/organizations/" + orgId + "/conversions/summary?days=30",
                bearerHeaders(owner));
        assertStatus(summaryResp, 200, "conversion summary");
        assertThat(((Number) jsonPath(summaryResp.getBody(), "$.totalEvents")).longValue()).isEqualTo(2L);
        assertThat(((Number) jsonPath(summaryResp.getBody(), "$.totalConversions")).longValue()).isEqualTo(1L);
        assertThat(((Number) jsonPath(summaryResp.getBody(), "$.formSubmits")).longValue()).isEqualTo(1L);

        ResponseEntity<String> funnelResp = get(
                "/api/v1/organizations/" + orgId + "/conversions/funnel?days=30",
                bearerHeaders(owner));
        assertStatus(funnelResp, 200, "conversion funnel");
        assertThat(funnelResp.getBody()).contains("Page Views").contains("Lead & Contact Actions");

        // 5. Forged PURCHASE and QUALIFIED_LEAD on public endpoint are rejected
        ResponseEntity<String> forgedPurchase = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "forged-purchase-1",
                "websiteId", websiteId,
                "eventType", "PURCHASE",
                "valueEtb", 99999
        ), jsonHeaders());
        assertStatus(forgedPurchase, 400, "forged public purchase rejected");

        ResponseEntity<String> forgedQual = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "forged-qual-1",
                "websiteId", websiteId,
                "eventType", "QUALIFIED_LEAD"
        ), jsonHeaders());
        assertStatus(forgedQual, 400, "forged public qualified lead rejected");

        // 6. Invalid websiteId and orgSlug rejected
        ResponseEntity<String> badSite = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "bad-site-1",
                "websiteId", UUID.randomUUID().toString(),
                "eventType", "PHONE_CLICK"
        ), jsonHeaders());
        assertStatus(badSite, 404, "unknown websiteId rejected");

        ResponseEntity<String> badSlug = post("/api/v1/public/tracking/events", Map.of(
                "eventId", "bad-slug-1",
                "orgSlug", "nonexistent-org-slug-xyz",
                "eventType", "PHONE_CLICK"
        ), jsonHeaders());
        assertStatus(badSlug, 404, "unknown orgSlug rejected");

        // 7. Lead qualification in CRM triggers deduplicated QUALIFIED_LEAD conversion
        String leadId = jsonStr(formResp.getBody(), "$.leadId");
        ResponseEntity<String> qualTransition = patch(
                "/api/v1/organizations/" + orgId + "/leads/" + leadId + "/stage",
                Map.of("stage", "QUALIFIED"),
                bearerHeaders(owner));
        assertStatus(qualTransition, 200, "transition lead to QUALIFIED");

        // Repeated server-side QUALIFIED_LEAD for same leadId is deduplicated
        ResponseEntity<String> repeatQual = post(
                "/api/v1/organizations/" + orgId + "/conversions/events",
                Map.of(
                        "eventId", "manual-qual-repeat-1",
                        "eventType", "QUALIFIED_LEAD",
                        "leadId", leadId
                ),
                bearerHeaders(owner));
        assertStatus(repeatQual, 200, "repeated qualification deduplicated");
        assertThat((Boolean) jsonPath(repeatQual.getBody(), "$.deduplicated")).isTrue();
    }
}
