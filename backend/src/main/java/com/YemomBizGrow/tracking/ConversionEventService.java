package com.YemomBizGrow.tracking;

import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.common.exception.TooManyRequestsException;
import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.common.util.EthiopianPhoneNormalizer;
import com.YemomBizGrow.common.util.TokenHasher;
import com.YemomBizGrow.crm.Lead;
import com.YemomBizGrow.crm.LeadActivity;
import com.YemomBizGrow.crm.LeadActivityRepository;
import com.YemomBizGrow.crm.LeadActivityType;
import com.YemomBizGrow.crm.LeadQualifiedEvent;
import com.YemomBizGrow.crm.LeadRepository;
import com.YemomBizGrow.crm.LeadSource;
import com.YemomBizGrow.crm.LeadStage;
import com.YemomBizGrow.crm.LeadStatus;
import com.YemomBizGrow.marketing.MarketingCampaign;
import com.YemomBizGrow.marketing.MarketingCampaignRepository;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.organization.Organization;
import com.YemomBizGrow.organization.OrganizationRepository;
import com.YemomBizGrow.organization.OrganizationStatus;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.CampaignConversionSummary;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ConversionFunnelResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ConversionSummaryResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventIngestResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventResponse;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.EventTypeCount;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.FunnelStage;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.PublicEventRequest;
import com.YemomBizGrow.tracking.dto.TrackingEventDto.ServerEventRequest;
import com.YemomBizGrow.website.Website;
import com.YemomBizGrow.website.WebsiteRepository;
import com.YemomBizGrow.website.WebsiteStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ConversionEventService {

    private static final Logger log = LoggerFactory.getLogger(ConversionEventService.class);

    private static final Set<String> SENSITIVE_META_KEYS = Set.of(
            "password", "passwd", "secret", "token", "card", "cvv", "cvc",
            "credit", "ssn", "pin", "auth", "authorization", "cookie", "phone", "email"
    );
    private static final int MAX_METADATA_ENTRIES = 32;
    private static final int MAX_METADATA_VALUE_CHARS = 500;

    private static final RedisScript<Long> INCR_EXPIRE_SCRIPT = new DefaultRedisScript<>(
            "local current = redis.call('INCR', KEYS[1]) " +
            "if current == 1 then " +
            "    redis.call('EXPIRE', KEYS[1], ARGV[1]) " +
            "end " +
            "return current",
            Long.class
    );

    private static final ConcurrentHashMap<String, long[]> FALLBACK_RATE_CACHE = new ConcurrentHashMap<>();
    private static final int PUBLIC_RATE_LIMIT_MAX = 120;
    private static final long RATE_LIMIT_WINDOW_MS = 60_000L; // 1 minute

    private final TrackingEventRepository eventRepository;
    private final VisitorAttributionRepository attributionRepository;
    private final WebsiteRepository websiteRepository;
    private final OrganizationRepository organizationRepository;
    private final MarketingCampaignRepository campaignRepository;
    private final LeadRepository leadRepository;
    private final LeadActivityRepository leadActivityRepository;
    private final AccessControlService accessControlService;
    private final AuditService auditService;
    private final StringRedisTemplate redisTemplate;

    @Autowired
    public ConversionEventService(
            TrackingEventRepository eventRepository,
            VisitorAttributionRepository attributionRepository,
            WebsiteRepository websiteRepository,
            OrganizationRepository organizationRepository,
            MarketingCampaignRepository campaignRepository,
            LeadRepository leadRepository,
            LeadActivityRepository leadActivityRepository,
            AccessControlService accessControlService,
            AuditService auditService,
            @Autowired(required = false) StringRedisTemplate redisTemplate
    ) {
        this.eventRepository = eventRepository;
        this.attributionRepository = attributionRepository;
        this.websiteRepository = websiteRepository;
        this.organizationRepository = organizationRepository;
        this.campaignRepository = campaignRepository;
        this.leadRepository = leadRepository;
        this.leadActivityRepository = leadActivityRepository;
        this.accessControlService = accessControlService;
        this.auditService = auditService;
        this.redisTemplate = redisTemplate;
    }

    /**
     * Public conversion event ingestion.
     * Resolves organizationId strictly from websiteId or orgSlug (never from untrusted input).
     */
    @Transactional
    public EventIngestResponse recordPublicEvent(PublicEventRequest request, String clientIp, String userAgent) {
        enforcePublicRateLimit(clientIp);

        if (request.eventType() == TrackingEventType.PURCHASE
                || request.eventType() == TrackingEventType.QUALIFIED_LEAD) {
            throw new BadRequestException(
                    "PURCHASE and QUALIFIED_LEAD events must be recorded server-side via authenticated API.");
        }
        if (request.eventType() == TrackingEventType.CUSTOM
                && (request.eventName() == null || request.eventName().isBlank())) {
            throw new BadRequestException("eventName is required for CUSTOM events.");
        }

        UUID organizationId;
        UUID resolvedWebsiteId = null;

        if (request.websiteId() != null) {
            Website website = websiteRepository.findById(request.websiteId())
                    .orElseThrow(() -> new NotFoundException("Website not found."));
            if (website.getStatus() != WebsiteStatus.ACTIVE) {
                throw new BadRequestException("Website is not active.");
            }
            organizationId = website.getOrganizationId();
            resolvedWebsiteId = website.getId();
        } else if (request.orgSlug() != null && !request.orgSlug().isBlank()) {
            Organization org = organizationRepository.findBySlug(request.orgSlug().trim().toLowerCase(Locale.ROOT))
                    .orElseThrow(() -> new NotFoundException("Organization not found."));
            if (org.getStatus() != OrganizationStatus.ACTIVE) {
                throw new NotFoundException("Organization not found.");
            }
            organizationId = org.getId();
        } else {
            throw new BadRequestException("Either websiteId or orgSlug is required.");
        }

        String normalizedEventId = request.eventId().trim();
        Optional<TrackingEvent> existing = eventRepository.findByEventIdAndOrganizationId(normalizedEventId, organizationId);
        if (existing.isPresent()) {
            TrackingEvent ev = existing.get();
            return new EventIngestResponse(
                    ev.getId(), ev.getEventId(), ev.getEventType(), true,
                    ev.getLeadId(), ev.getCampaignId(), ev.getReceivedAt());
        }

        // Resolve campaign from utmCampaign
        UUID campaignId = resolveCampaignId(organizationId, request.utmCampaign());

        // Update first/last touch attribution if clientId is present
        upsertVisitorAttribution(
                organizationId, request.clientId(),
                request.utmSource(), request.utmMedium(), request.utmCampaign(),
                request.utmTerm(), request.utmContent(),
                request.referrer(), request.landingPage()
        );

        // Optionally create CRM lead for FORM_SUBMIT / SIGNUP / QUALIFIED_LEAD if contact info is provided
        UUID leadId = maybeCreateLeadFromEvent(organizationId, request, campaignId);

        TrackingEvent event = new TrackingEvent();
        event.setEventId(normalizedEventId);
        event.setOrganizationId(organizationId);
        event.setWebsiteId(resolvedWebsiteId);
        event.setEventType(request.eventType());
        event.setEventName(trimOrNull(request.eventName()));
        event.setUtmSource(trimOrNull(request.utmSource()));
        event.setUtmMedium(trimOrNull(request.utmMedium()));
        event.setUtmCampaign(normalizeUtmCampaign(request.utmCampaign()));
        event.setUtmTerm(trimOrNull(request.utmTerm()));
        event.setUtmContent(trimOrNull(request.utmContent()));
        event.setReferrer(trimOrNull(request.referrer()));
        event.setLandingPage(trimOrNull(request.landingPage()));
        event.setValueEtb(request.valueEtb());
        event.setCurrency(request.currency() != null && !request.currency().isBlank() ? request.currency().trim().toUpperCase(Locale.ROOT) : "ETB");
        event.setLeadId(leadId);
        event.setCampaignId(campaignId);
        event.setClientId(trimOrNull(request.clientId()));
        event.setSessionId(trimOrNull(request.sessionId()));
        event.setUserAgent(trimOrNull(userAgent));
        event.setIpHash(clientIp != null && !clientIp.isBlank() ? TokenHasher.sha256Hex(clientIp) : null);
        event.setMetadata(sanitizeMetadata(request.metadata()));
        event.setReceivedAt(Instant.now());

        try {
            TrackingEvent saved = eventRepository.saveAndFlush(event);
            return new EventIngestResponse(
                    saved.getId(), saved.getEventId(), saved.getEventType(), false,
                    saved.getLeadId(), saved.getCampaignId(), saved.getReceivedAt());
        } catch (DataIntegrityViolationException ex) {
            // Concurrent duplicate event_id for the same organization
            TrackingEvent dup = eventRepository.findByEventIdAndOrganizationId(normalizedEventId, organizationId)
                    .orElseThrow(() -> ex);
            return new EventIngestResponse(
                    dup.getId(), dup.getEventId(), dup.getEventType(), true,
                    dup.getLeadId(), dup.getCampaignId(), dup.getReceivedAt());
        }
    }

    /**
     * Authenticated server-side conversion ingestion (e.g., backend checkout, CRM qualification).
     */
    @Transactional
    public EventIngestResponse recordServerEvent(UUID actorUserId, UUID organizationId, ServerEventRequest request) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.CONVERSION_MANAGE);

        if (request.eventType() == TrackingEventType.CUSTOM
                && (request.eventName() == null || request.eventName().isBlank())) {
            throw new BadRequestException("eventName is required for CUSTOM events.");
        }
        if (request.websiteId() != null) {
            websiteRepository.findByIdAndOrganizationId(request.websiteId(), organizationId)
                    .orElseThrow(() -> new NotFoundException("Website not found in this organization."));
        }
        if (request.leadId() != null) {
            Lead lead = leadRepository.findByIdAndOrganizationId(request.leadId(), organizationId)
                    .orElseThrow(() -> new NotFoundException("Lead not found in this organization."));
            if (request.eventType() == TrackingEventType.QUALIFIED_LEAD) {
                if (lead.getStage() != LeadStage.QUALIFIED
                        && lead.getStage() != LeadStage.PROPOSAL
                        && lead.getStage() != LeadStage.NEGOTIATION
                        && lead.getStage() != LeadStage.WON) {
                    throw new BadRequestException(
                            "Lead must be in QUALIFIED (or later active) stage in CRM before recording a QUALIFIED_LEAD conversion.");
                }
                Optional<TrackingEvent> existingQual = eventRepository.findByOrganizationIdAndLeadIdAndEventType(
                        organizationId, lead.getId(), TrackingEventType.QUALIFIED_LEAD);
                if (existingQual.isPresent()) {
                    TrackingEvent ev = existingQual.get();
                    return new EventIngestResponse(
                            ev.getId(), ev.getEventId(), ev.getEventType(), true,
                            ev.getLeadId(), ev.getCampaignId(), ev.getReceivedAt());
                }
            }
        } else if (request.eventType() == TrackingEventType.QUALIFIED_LEAD) {
            throw new BadRequestException("leadId is required for QUALIFIED_LEAD events.");
        }

        String normalizedEventId = request.eventId().trim();
        Optional<TrackingEvent> existing = eventRepository.findByEventIdAndOrganizationId(normalizedEventId, organizationId);
        if (existing.isPresent()) {
            TrackingEvent ev = existing.get();
            return new EventIngestResponse(
                    ev.getId(), ev.getEventId(), ev.getEventType(), true,
                    ev.getLeadId(), ev.getCampaignId(), ev.getReceivedAt());
        }

        UUID campaignId = request.campaignId();
        if (campaignId != null) {
            campaignRepository.findByIdAndOrganizationId(campaignId, organizationId)
                    .orElseThrow(() -> new NotFoundException("Campaign not found in this organization."));
        } else {
            campaignId = resolveCampaignId(organizationId, request.utmCampaign());
        }

        upsertVisitorAttribution(
                organizationId, request.clientId(),
                request.utmSource(), request.utmMedium(), request.utmCampaign(),
                request.utmTerm(), request.utmContent(),
                request.referrer(), request.landingPage()
        );

        TrackingEvent event = new TrackingEvent();
        event.setEventId(normalizedEventId);
        event.setOrganizationId(organizationId);
        event.setWebsiteId(request.websiteId());
        event.setEventType(request.eventType());
        event.setEventName(trimOrNull(request.eventName()));
        event.setUtmSource(trimOrNull(request.utmSource()));
        event.setUtmMedium(trimOrNull(request.utmMedium()));
        event.setUtmCampaign(normalizeUtmCampaign(request.utmCampaign()));
        event.setUtmTerm(trimOrNull(request.utmTerm()));
        event.setUtmContent(trimOrNull(request.utmContent()));
        event.setReferrer(trimOrNull(request.referrer()));
        event.setLandingPage(trimOrNull(request.landingPage()));
        event.setValueEtb(request.valueEtb());
        event.setCurrency(request.currency() != null && !request.currency().isBlank() ? request.currency().trim().toUpperCase(Locale.ROOT) : "ETB");
        event.setLeadId(request.leadId());
        event.setCampaignId(campaignId);
        event.setClientId(trimOrNull(request.clientId()));
        event.setSessionId(trimOrNull(request.sessionId()));
        event.setMetadata(sanitizeMetadata(request.metadata()));
        event.setReceivedAt(Instant.now());

        try {
            TrackingEvent saved = eventRepository.saveAndFlush(event);
            auditService.record(actorUserId, organizationId, AuditAction.CONVERSION_EVENT_RECEIVED,
                    "TrackingEvent", saved.getId(),
                    Map.of("eventType", saved.getEventType().name(), "eventId", saved.getEventId()));
            return new EventIngestResponse(
                    saved.getId(), saved.getEventId(), saved.getEventType(), false,
                    saved.getLeadId(), saved.getCampaignId(), saved.getReceivedAt());
        } catch (DataIntegrityViolationException ex) {
            TrackingEvent dup = eventRepository.findByEventIdAndOrganizationId(normalizedEventId, organizationId)
                    .orElseThrow(() -> ex);
            return new EventIngestResponse(
                    dup.getId(), dup.getEventId(), dup.getEventType(), true,
                    dup.getLeadId(), dup.getCampaignId(), dup.getReceivedAt());
        }
    }

    @Transactional(readOnly = true)
    public PageResponse<EventResponse> listEvents(
            UUID actorUserId, UUID organizationId, TrackingEventType eventType, Pageable pageable) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.CONVERSION_VIEW);
        Page<TrackingEvent> page = eventType != null
                ? eventRepository.findByOrganizationIdAndEventType(organizationId, eventType, pageable)
                : eventRepository.findByOrganizationId(organizationId, pageable);
        return PageResponse.from(page.map(EventResponse::from));
    }

    @Transactional(readOnly = true)
    public ConversionSummaryResponse getSummary(UUID actorUserId, UUID organizationId, int days) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.CONVERSION_VIEW);
        int boundedDays = Math.max(1, Math.min(days, 365));
        Instant since = Instant.now().minus(boundedDays, ChronoUnit.DAYS);

        List<Object[]> typeRows = eventRepository.countByTypeAfter(organizationId, since);
        Map<TrackingEventType, Long> counts = new EnumMap<>(TrackingEventType.class);
        List<EventTypeCount> byEventType = new ArrayList<>();
        long totalEvents = 0;

        for (Object[] row : typeRows) {
            TrackingEventType type = (TrackingEventType) row[0];
            long count = ((Number) row[1]).longValue();
            counts.put(type, count);
            byEventType.add(new EventTypeCount(type, count));
            totalEvents += count;
        }

        long formSubmits = counts.getOrDefault(TrackingEventType.FORM_SUBMIT, 0L);
        long phoneClicks = counts.getOrDefault(TrackingEventType.PHONE_CLICK, 0L);
        long whatsappClicks = counts.getOrDefault(TrackingEventType.WHATSAPP_CLICK, 0L);
        long signups = counts.getOrDefault(TrackingEventType.SIGNUP, 0L);
        long purchases = counts.getOrDefault(TrackingEventType.PURCHASE, 0L);
        long qualifiedLeads = counts.getOrDefault(TrackingEventType.QUALIFIED_LEAD, 0L);
        long totalConversions = formSubmits + phoneClicks + whatsappClicks + signups + purchases + qualifiedLeads;

        // Compute total conversion value from events in window
        List<TrackingEvent> recentEvents = eventRepository.findByOrganizationId(organizationId, Pageable.unpaged()).getContent();
        BigDecimal totalValue = BigDecimal.ZERO;
        Map<UUID, BigDecimal> valueByCampaign = new java.util.HashMap<>();
        for (TrackingEvent ev : recentEvents) {
            if (!ev.getReceivedAt().isBefore(since) && ev.getValueEtb() != null) {
                totalValue = totalValue.add(ev.getValueEtb());
                if (ev.getCampaignId() != null) {
                    valueByCampaign.merge(ev.getCampaignId(), ev.getValueEtb(), BigDecimal::add);
                }
            }
        }

        List<Object[]> campaignRows = eventRepository.conversionsByCampaignAfter(organizationId, since);
        List<CampaignConversionSummary> byCampaign = new ArrayList<>();
        for (Object[] row : campaignRows) {
            UUID cid = (UUID) row[0];
            long cnt = ((Number) row[1]).longValue();
            MarketingCampaign camp = campaignRepository.findByIdAndOrganizationId(cid, organizationId).orElse(null);
            if (camp != null) {
                byCampaign.add(new CampaignConversionSummary(
                        cid,
                        camp.getName(),
                        camp.getUtmCampaign(),
                        cnt,
                        valueByCampaign.getOrDefault(cid, BigDecimal.ZERO)
                ));
            }
        }

        return new ConversionSummaryResponse(
                totalEvents,
                totalConversions,
                formSubmits,
                phoneClicks,
                whatsappClicks,
                signups,
                purchases,
                qualifiedLeads,
                totalValue,
                byEventType,
                byCampaign
        );
    }

    @Transactional(readOnly = true)
    public ConversionFunnelResponse getFunnel(UUID actorUserId, UUID organizationId, int days) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.CONVERSION_VIEW);
        int boundedDays = Math.max(1, Math.min(days, 365));
        Instant since = Instant.now().minus(boundedDays, ChronoUnit.DAYS);

        List<Object[]> typeRows = eventRepository.countByTypeAfter(organizationId, since);
        Map<TrackingEventType, Long> counts = new EnumMap<>(TrackingEventType.class);
        for (Object[] row : typeRows) {
            counts.put((TrackingEventType) row[0], ((Number) row[1]).longValue());
        }

        long pageViews = counts.getOrDefault(TrackingEventType.PAGE_VIEW, 0L);
        long engagements = counts.getOrDefault(TrackingEventType.PHONE_CLICK, 0L)
                + counts.getOrDefault(TrackingEventType.WHATSAPP_CLICK, 0L)
                + counts.getOrDefault(TrackingEventType.FORM_SUBMIT, 0L)
                + counts.getOrDefault(TrackingEventType.SIGNUP, 0L);
        long qualified = counts.getOrDefault(TrackingEventType.QUALIFIED_LEAD, 0L);
        long purchases = counts.getOrDefault(TrackingEventType.PURCHASE, 0L);

        List<FunnelStage> stages = List.of(
                new FunnelStage("Page Views", pageViews, 100.0),
                new FunnelStage("Lead & Contact Actions", engagements, rate(engagements, pageViews)),
                new FunnelStage("Qualified Leads", qualified, rate(qualified, engagements)),
                new FunnelStage("Purchases", purchases, rate(purchases, qualified))
        );

        return new ConversionFunnelResponse(boundedDays, stages);
    }

    private double rate(long current, long previous) {
        if (previous <= 0) {
            return 0.0;
        }
        return Math.round((current * 10000.0) / previous) / 100.0;
    }

    private UUID resolveCampaignId(UUID organizationId, String utmCampaign) {
        String normalized = normalizeUtmCampaign(utmCampaign);
        if (normalized == null) {
            return null;
        }
        return campaignRepository.findByOrganizationIdAndUtmCampaign(organizationId, normalized)
                .map(MarketingCampaign::getId)
                .orElse(null);
    }

    private void upsertVisitorAttribution(
            UUID organizationId,
            String clientId,
            String utmSource,
            String utmMedium,
            String utmCampaign,
            String utmTerm,
            String utmContent,
            String referrer,
            String landingPage
    ) {
        String cleanClientId = trimOrNull(clientId);
        if (cleanClientId == null) {
            return;
        }
        Instant now = Instant.now();
        VisitorAttribution attr = attributionRepository.findByOrganizationIdAndClientId(organizationId, cleanClientId)
                .orElse(null);

        if (attr == null) {
            attr = new VisitorAttribution();
            attr.setOrganizationId(organizationId);
            attr.setClientId(cleanClientId);
            attr.setFirstUtmSource(trimOrNull(utmSource));
            attr.setFirstUtmMedium(trimOrNull(utmMedium));
            attr.setFirstUtmCampaign(normalizeUtmCampaign(utmCampaign));
            attr.setFirstUtmTerm(trimOrNull(utmTerm));
            attr.setFirstUtmContent(trimOrNull(utmContent));
            attr.setFirstReferrer(trimOrNull(referrer));
            attr.setFirstLandingPage(trimOrNull(landingPage));
            attr.setFirstSeenAt(now);
            attr.setCreatedAt(now);
        }

        if (trimOrNull(utmSource) != null || trimOrNull(utmCampaign) != null || trimOrNull(referrer) != null) {
            attr.setLastUtmSource(trimOrNull(utmSource));
            attr.setLastUtmMedium(trimOrNull(utmMedium));
            attr.setLastUtmCampaign(normalizeUtmCampaign(utmCampaign));
            attr.setLastUtmTerm(trimOrNull(utmTerm));
            attr.setLastUtmContent(trimOrNull(utmContent));
            attr.setLastReferrer(trimOrNull(referrer));
            attr.setLastLandingPage(trimOrNull(landingPage));
        }
        attr.setLastSeenAt(now);
        attr.setUpdatedAt(now);
        attributionRepository.save(attr);
    }

    @EventListener
    @Transactional
    public void onLeadQualified(LeadQualifiedEvent event) {
        if (eventRepository.findByOrganizationIdAndLeadIdAndEventType(
                event.organizationId(), event.leadId(), TrackingEventType.QUALIFIED_LEAD).isPresent()) {
            return;
        }
        String deterministicEventId = "lead-qualified-" + event.leadId();
        if (eventRepository.existsByEventIdAndOrganizationId(deterministicEventId, event.organizationId())) {
            return;
        }
        TrackingEvent te = new TrackingEvent();
        te.setEventId(deterministicEventId);
        te.setOrganizationId(event.organizationId());
        te.setEventType(TrackingEventType.QUALIFIED_LEAD);
        te.setEventName("crm_lead_qualified");
        te.setLeadId(event.leadId());
        te.setCampaignId(event.campaignId());
        te.setValueEtb(event.estimatedValueEtb());
        te.setCurrency("ETB");
        te.setReceivedAt(Instant.now());
        try {
            eventRepository.saveAndFlush(te);
        } catch (DataIntegrityViolationException ignored) {
            // Concurrent qualification deduplicated by uq_event_org
        }
    }

    private UUID maybeCreateLeadFromEvent(UUID organizationId, PublicEventRequest request, UUID campaignId) {
        if (request.eventType() != TrackingEventType.FORM_SUBMIT) {
            return null;
        }
        boolean hasContact = trimOrNull(request.leadEmail()) != null
                || trimOrNull(request.leadPhoneNumber()) != null
                || trimOrNull(request.leadFirstName()) != null;
        if (!hasContact) {
            return null;
        }

        String email = trimOrNull(request.leadEmail());
        if (email != null) {
            Optional<Lead> existingByEmail = leadRepository.findByOrganizationIdAndEmailIgnoreCase(
                    organizationId, email.toLowerCase(Locale.ROOT));
            if (existingByEmail.isPresent()) {
                return existingByEmail.get().getId();
            }
        }

        Lead lead = new Lead();
        lead.setOrganizationId(organizationId);
        String firstName = trimOrNull(request.leadFirstName());
        lead.setFirstName(firstName != null ? firstName : "Website Visitor");
        lead.setLastName(trimOrNull(request.leadLastName()));
        lead.setEmail(email != null ? email.toLowerCase(Locale.ROOT) : null);

        String phone = trimOrNull(request.leadPhoneNumber());
        if (phone != null) {
            String normalized = EthiopianPhoneNormalizer.normalize(phone);
            lead.setPhoneNumber(normalized != null ? normalized : phone);
        }
        lead.setCompanyName(trimOrNull(request.leadCompanyName()));
        lead.setSource(campaignId != null ? LeadSource.CAMPAIGN : LeadSource.WEBSITE_FORM);
        lead.setStage(LeadStage.NEW);
        lead.setStatus(LeadStatus.ACTIVE);
        lead.setCampaignId(campaignId);
        lead.setEstimatedValueEtb(request.valueEtb());
        lead = leadRepository.save(lead);

        LeadActivity activity = new LeadActivity();
        activity.setOrganizationId(organizationId);
        activity.setLeadId(lead.getId());
        activity.setActivityType(LeadActivityType.FORM_SUBMISSION);
        activity.setDescription("Lead captured from conversion event (FORM_SUBMIT)");
        leadActivityRepository.save(activity);

        return lead.getId();
    }

    private Map<String, Object> sanitizeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        if (metadata.size() > MAX_METADATA_ENTRIES) {
            throw new BadRequestException("Event metadata exceeds maximum of " + MAX_METADATA_ENTRIES + " entries.");
        }
        Map<String, Object> clean = new LinkedHashMap<>();
        metadata.forEach((key, value) -> {
            if (key == null || key.isBlank() || key.length() > 100) {
                return;
            }
            String lower = key.toLowerCase(Locale.ROOT);
            boolean sensitive = SENSITIVE_META_KEYS.stream().anyMatch(lower::contains);
            if (!sensitive && value != null) {
                String strVal = String.valueOf(value);
                if (strVal.length() > MAX_METADATA_VALUE_CHARS) {
                    throw new BadRequestException("Event metadata value for '" + key + "' exceeds " + MAX_METADATA_VALUE_CHARS + " characters.");
                }
                clean.put(key, value);
            }
        });
        return clean.isEmpty() ? null : clean;
    }

    private String trimOrNull(String val) {
        if (val == null || val.isBlank()) {
            return null;
        }
        return val.trim();
    }

    private String normalizeUtmCampaign(String raw) {
        String trimmed = trimOrNull(raw);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    private void enforcePublicRateLimit(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return;
        }
        if (redisTemplate != null) {
            try {
                String key = "tracking:event:ip:" + TokenHasher.sha256Hex(clientIp);
                Long count = redisTemplate.execute(
                        INCR_EXPIRE_SCRIPT,
                        Collections.singletonList(key),
                        "60"
                );
                if (count != null && count > PUBLIC_RATE_LIMIT_MAX) {
                    throw new TooManyRequestsException("Too many tracking events from your network.");
                }
                return;
            } catch (TooManyRequestsException e) {
                throw e;
            } catch (Exception e) {
                log.warn("Redis rate limit unavailable for public tracking, falling back to in-memory: {}", e.getMessage());
            }
        }

        long now = System.currentTimeMillis();
        if (FALLBACK_RATE_CACHE.size() > 10_000) {
            FALLBACK_RATE_CACHE.entrySet().removeIf(entry -> now - entry.getValue()[1] > RATE_LIMIT_WINDOW_MS);
        }
        long[] stats = FALLBACK_RATE_CACHE.compute(clientIp, (ip, current) -> {
            if (current == null || now - current[1] > RATE_LIMIT_WINDOW_MS) {
                return new long[]{1L, now};
            }
            current[0]++;
            return current;
        });
        if (stats[0] > PUBLIC_RATE_LIMIT_MAX) {
            throw new TooManyRequestsException("Too many tracking events from your network.");
        }
    }
}
