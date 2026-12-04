package com.YemomBizGrow.tracking;

import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.crm.Lead;
import com.YemomBizGrow.crm.LeadActivityRepository;
import com.YemomBizGrow.crm.LeadRepository;
import com.YemomBizGrow.crm.LeadStage;
import com.YemomBizGrow.marketing.MarketingCampaign;
import com.YemomBizGrow.marketing.MarketingCampaignRepository;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.organization.OrganizationRepository;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventIngestResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.PublicEventRequest;
import com.YemomBizGrow.website.Website;
import com.YemomBizGrow.website.WebsiteRepository;
import com.YemomBizGrow.website.WebsiteStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConversionEventServiceTest {

    @Mock private TrackingEventRepository eventRepository;
    @Mock private VisitorAttributionRepository attributionRepository;
    @Mock private WebsiteRepository websiteRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private MarketingCampaignRepository campaignRepository;
    @Mock private LeadRepository leadRepository;
    @Mock private LeadActivityRepository leadActivityRepository;
    @Mock private AccessControlService accessControlService;
    @Mock private AuditService auditService;

    private ConversionEventService service;
    private UUID orgId;
    private UUID websiteId;
    private UUID campaignId;

    @BeforeEach
    void setUp() {
        service = new ConversionEventService(
                eventRepository, attributionRepository, websiteRepository,
                organizationRepository, campaignRepository, leadRepository,
                leadActivityRepository, accessControlService, auditService, null
        );
        orgId = UUID.randomUUID();
        websiteId = UUID.randomUUID();
        campaignId = UUID.randomUUID();
    }

    @Test
    void deduplicatesRepeatedEventIdForSameOrganization() {
        Website site = new Website();
        site.setId(websiteId);
        site.setOrganizationId(orgId);
        site.setStatus(WebsiteStatus.ACTIVE);

        TrackingEvent existing = new TrackingEvent();
        existing.setId(UUID.randomUUID());
        existing.setEventId("evt-dup-1");
        existing.setEventType(TrackingEventType.FORM_SUBMIT);
        existing.setReceivedAt(Instant.now());

        when(websiteRepository.findById(websiteId)).thenReturn(Optional.of(site));
        when(eventRepository.findByEventIdAndOrganizationId("evt-dup-1", orgId))
                .thenReturn(Optional.of(existing));

        EventIngestResponse resp = service.recordPublicEvent(new PublicEventRequest(
                "evt-dup-1", websiteId, null, TrackingEventType.FORM_SUBMIT, "contact_form",
                null, null, null, null, null, null, null,
                new BigDecimal("1500.00"), "ETB", "client-1", "sess-1",
                null, null, null, null, null, null
        ), "196.188.1.10", "Mozilla/5.0");

        assertThat(resp.deduplicated()).isTrue();
        assertThat(resp.id()).isEqualTo(existing.getId());
    }

    @Test
    void rejectsForgedPurchaseOrQualifiedLeadOnPublicEndpoint() {
        assertThatThrownBy(() -> service.recordPublicEvent(new PublicEventRequest(
                "evt-forged-1", websiteId, null, TrackingEventType.PURCHASE, "checkout",
                null, null, null, null, null, null, null,
                new BigDecimal("9999.00"), "ETB", "client-1", "sess-1",
                null, null, null, null, null, null
        ), "196.188.1.10", "Mozilla/5.0")).isInstanceOf(BadRequestException.class);

        assertThatThrownBy(() -> service.recordPublicEvent(new PublicEventRequest(
                "evt-forged-2", websiteId, null, TrackingEventType.QUALIFIED_LEAD, "qual",
                null, null, null, null, null, null, null,
                null, "ETB", "client-1", "sess-1",
                "Fake", "Lead", "fake@example.et", null, null, null
        ), "196.188.1.10", "Mozilla/5.0")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void signupDoesNotCreateCrmLeadAndOversizedMetadataIsRejected() {
        Website site = new Website();
        site.setId(websiteId);
        site.setOrganizationId(orgId);
        site.setStatus(WebsiteStatus.ACTIVE);

        when(websiteRepository.findById(websiteId)).thenReturn(Optional.of(site));
        when(eventRepository.findByEventIdAndOrganizationId("evt-signup-1", orgId)).thenReturn(Optional.empty());
        when(eventRepository.saveAndFlush(any(TrackingEvent.class))).thenAnswer(inv -> {
            TrackingEvent ev = inv.getArgument(0);
            ev.setId(UUID.randomUUID());
            return ev;
        });

        EventIngestResponse resp = service.recordPublicEvent(new PublicEventRequest(
                "evt-signup-1", websiteId, null, TrackingEventType.SIGNUP, "user_signup",
                null, null, null, null, null, null, null,
                null, "ETB", "client-2", "sess-2",
                "Test", "User", "signup@example.et", null, null, null
        ), "196.188.1.10", "Mozilla/5.0");

        assertThat(resp.leadId()).isNull();
        verify(leadRepository, never()).save(any());

        // Oversized metadata value rejected
        assertThatThrownBy(() -> service.recordPublicEvent(new PublicEventRequest(
                "evt-big-1", websiteId, null, TrackingEventType.PHONE_CLICK, "call",
                null, null, null, null, null, null, null,
                null, "ETB", "client-2", "sess-2",
                null, null, null, null, null,
                Map.of("huge", "x".repeat(600))
        ), "196.188.1.10", "Mozilla/5.0")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void resolvesCampaignCreatesLeadAndStripsSensitiveMetadata() {
        Website site = new Website();
        site.setId(websiteId);
        site.setOrganizationId(orgId);
        site.setStatus(WebsiteStatus.ACTIVE);

        MarketingCampaign camp = new MarketingCampaign();
        camp.setId(campaignId);
        camp.setOrganizationId(orgId);
        camp.setUtmCampaign("spring_promo");

        when(websiteRepository.findById(websiteId)).thenReturn(Optional.of(site));
        when(eventRepository.findByEventIdAndOrganizationId("evt-form-1", orgId)).thenReturn(Optional.empty());
        when(campaignRepository.findByOrganizationIdAndUtmCampaign(orgId, "spring_promo")).thenReturn(Optional.of(camp));
        when(attributionRepository.findByOrganizationIdAndClientId(orgId, "client-abc")).thenReturn(Optional.empty());
        when(leadRepository.save(any(Lead.class))).thenAnswer(inv -> {
            Lead l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            return l;
        });
        when(eventRepository.saveAndFlush(any(TrackingEvent.class))).thenAnswer(inv -> {
            TrackingEvent ev = inv.getArgument(0);
            ev.setId(UUID.randomUUID());
            return ev;
        });

        EventIngestResponse resp = service.recordPublicEvent(new PublicEventRequest(
                "evt-form-1", websiteId, null, TrackingEventType.FORM_SUBMIT, "contact_form",
                "google", "cpc", "Spring_Promo", null, null, "https://google.com", "https://example.com/contact",
                new BigDecimal("500.00"), "ETB", "client-abc", "sess-9",
                "Abebe", "Kebede", "abebe@example.et", "0911223344", "Abebe Trading",
                Map.of("formName", "hero_cta", "password", "should_be_stripped", "cardNumber", "4111")
        ), "196.188.1.20", "Mozilla/5.0");

        assertThat(resp.deduplicated()).isFalse();
        assertThat(resp.campaignId()).isEqualTo(campaignId);
        assertThat(resp.leadId()).isNotNull();

        ArgumentCaptor<TrackingEvent> evCaptor = ArgumentCaptor.forClass(TrackingEvent.class);
        verify(eventRepository).saveAndFlush(evCaptor.capture());
        TrackingEvent saved = evCaptor.getValue();
        assertThat(saved.getIpHash()).isNotNull().hasSize(64);
        assertThat(saved.getMetadata()).containsKey("formName");
        assertThat(saved.getMetadata()).doesNotContainKeys("password", "cardNumber");
    }
}
