package com.YemomBizGrow.tracking.dto;

import com.YemomBizGrow.tracking.TrackingEvent;
import com.YemomBizGrow.tracking.TrackingEventType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TrackingEventDto {

    private TrackingEventDto() {
    }

    /**
     * Public ingestion payload (website / GTM dataLayer / client tracker).
     * Never accepts organizationId directly — resolved from websiteId or orgSlug.
     */
    public record PublicEventRequest(
            @NotBlank(message = "eventId is required for deduplication")
            @Size(max = 128, message = "eventId must not exceed 128 characters")
            String eventId,

            UUID websiteId,

            @Size(max = 120)
            String orgSlug,

            @NotNull(message = "eventType is required")
            TrackingEventType eventType,

            @Size(max = 150)
            String eventName,

            @Size(max = 200) String utmSource,
            @Size(max = 200) String utmMedium,
            @Size(max = 200) String utmCampaign,
            @Size(max = 200) String utmTerm,
            @Size(max = 200) String utmContent,
            @Size(max = 2000) String referrer,
            @Size(max = 2000) String landingPage,

            @DecimalMin(value = "0.0", inclusive = true, message = "valueEtb must be non-negative")
            BigDecimal valueEtb,

            @Size(max = 10) String currency,
            @Size(max = 255) String clientId,
            @Size(max = 255) String sessionId,

            /** Optional lead capture fields when FORM_SUBMIT or SIGNUP creates/links a CRM lead. */
            @Size(max = 100) String leadFirstName,
            @Size(max = 100) String leadLastName,
            @Size(max = 255) String leadEmail,
            @Size(max = 50) String leadPhoneNumber,
            @Size(max = 200) String leadCompanyName,

            Map<String, Object> metadata
    ) {
    }

    /**
     * Authenticated server-side conversion ingestion payload.
     */
    public record ServerEventRequest(
            @NotBlank(message = "eventId is required for deduplication")
            @Size(max = 128)
            String eventId,

            UUID websiteId,

            @NotNull(message = "eventType is required")
            TrackingEventType eventType,

            @Size(max = 150)
            String eventName,

            @Size(max = 200) String utmSource,
            @Size(max = 200) String utmMedium,
            @Size(max = 200) String utmCampaign,
            @Size(max = 200) String utmTerm,
            @Size(max = 200) String utmContent,
            @Size(max = 2000) String referrer,
            @Size(max = 2000) String landingPage,

            @DecimalMin(value = "0.0", inclusive = true)
            BigDecimal valueEtb,

            @Size(max = 10) String currency,
            UUID leadId,
            UUID campaignId,
            @Size(max = 255) String clientId,
            @Size(max = 255) String sessionId,
            Map<String, Object> metadata
    ) {
    }

    public record EventIngestResponse(
            UUID id,
            String eventId,
            TrackingEventType eventType,
            boolean deduplicated,
            UUID leadId,
            UUID campaignId,
            Instant receivedAt
    ) {
    }

    public record EventResponse(
            UUID id,
            String eventId,
            UUID organizationId,
            UUID websiteId,
            TrackingEventType eventType,
            String eventName,
            String utmSource,
            String utmMedium,
            String utmCampaign,
            String referrer,
            String landingPage,
            BigDecimal valueEtb,
            String currency,
            UUID leadId,
            UUID campaignId,
            String clientId,
            String sessionId,
            Instant receivedAt
    ) {
        public static EventResponse from(TrackingEvent e) {
            return new EventResponse(
                    e.getId(),
                    e.getEventId(),
                    e.getOrganizationId(),
                    e.getWebsiteId(),
                    e.getEventType(),
                    e.getEventName(),
                    e.getUtmSource(),
                    e.getUtmMedium(),
                    e.getUtmCampaign(),
                    e.getReferrer(),
                    e.getLandingPage(),
                    e.getValueEtb(),
                    e.getCurrency(),
                    e.getLeadId(),
                    e.getCampaignId(),
                    e.getClientId(),
                    e.getSessionId(),
                    e.getReceivedAt()
            );
        }
    }

    public record EventTypeCount(
            TrackingEventType eventType,
            long count
    ) {
    }

    public record CampaignConversionSummary(
            UUID campaignId,
            String campaignName,
            String utmCampaign,
            long conversionsCount,
            BigDecimal totalValueEtb
    ) {
    }

    public record ConversionSummaryResponse(
            long totalEvents,
            long totalConversions,
            long formSubmits,
            long phoneClicks,
            long whatsappClicks,
            long signups,
            long purchases,
            long qualifiedLeads,
            BigDecimal totalConversionValueEtb,
            List<EventTypeCount> byEventType,
            List<CampaignConversionSummary> byCampaign
    ) {
    }

    public record FunnelStage(
            String stage,
            long count,
            double conversionRateFromPrevious
    ) {
    }

    public record ConversionFunnelResponse(
            int days,
            List<FunnelStage> stages
    ) {
    }
}
