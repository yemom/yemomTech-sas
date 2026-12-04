package com.YemomBizGrow.ai;

import com.YemomBizGrow.ai.dto.AiRecommendationResponse;
import com.YemomBizGrow.ai.dto.ChatbotConfigRequest;
import com.YemomBizGrow.ai.dto.ChatbotConfigResponse;
import com.YemomBizGrow.ai.dto.PublicChatMessageRequest;
import com.YemomBizGrow.ai.dto.PublicChatMessageResponse;
import com.YemomBizGrow.audit.AuditAction;
import com.YemomBizGrow.audit.AuditService;
import com.YemomBizGrow.common.exception.BadRequestException;
import com.YemomBizGrow.common.exception.NotFoundException;
import com.YemomBizGrow.common.exception.TooManyRequestsException;
import com.YemomBizGrow.common.response.PageResponse;
import com.YemomBizGrow.crm.Lead;
import com.YemomBizGrow.crm.LeadRepository;
import com.YemomBizGrow.crm.LeadSource;
import com.YemomBizGrow.crm.LeadStage;
import com.YemomBizGrow.crm.LeadStatus;
import com.YemomBizGrow.integration.google.GoogleAnalyticsSnapshotRepository;
import com.YemomBizGrow.integration.google.GoogleAnalyticsSnapshotRepository.AnalyticsTotals;
import com.YemomBizGrow.membership.AccessControlService;
import com.YemomBizGrow.membership.Permission;
import com.YemomBizGrow.organization.Organization;
import com.YemomBizGrow.organization.OrganizationRepository;
import com.YemomBizGrow.seo.SeoAudit;
import com.YemomBizGrow.seo.SeoAuditRepository;
import com.YemomBizGrow.seo.SeoAuditStatus;
import com.YemomBizGrow.website.Website;
import com.YemomBizGrow.website.WebsiteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final AiRecommendationRepository recommendationRepository;
    private final ChatbotConfigRepository chatbotConfigRepository;
    private final ChatbotConversationRepository conversationRepository;
    private final ChatbotMessageRepository messageRepository;
    private final OrganizationRepository organizationRepository;
    private final WebsiteRepository websiteRepository;
    private final SeoAuditRepository seoAuditRepository;
    private final LeadRepository leadRepository;
    private final GoogleAnalyticsSnapshotRepository gaSnapshotRepository;
    private final AccessControlService accessControlService;
    private final AiProvider aiProvider;
    private final AiGenerationGuard generationGuard;
    private final AuditService auditService;

    public AiService(
            AiRecommendationRepository recommendationRepository,
            ChatbotConfigRepository chatbotConfigRepository,
            ChatbotConversationRepository conversationRepository,
            ChatbotMessageRepository messageRepository,
            OrganizationRepository organizationRepository,
            WebsiteRepository websiteRepository,
            SeoAuditRepository seoAuditRepository,
            LeadRepository leadRepository,
            GoogleAnalyticsSnapshotRepository gaSnapshotRepository,
            AccessControlService accessControlService,
            AiProvider aiProvider,
            AiGenerationGuard generationGuard,
            AuditService auditService) {
        this.recommendationRepository = recommendationRepository;
        this.chatbotConfigRepository = chatbotConfigRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.organizationRepository = organizationRepository;
        this.websiteRepository = websiteRepository;
        this.seoAuditRepository = seoAuditRepository;
        this.leadRepository = leadRepository;
        this.gaSnapshotRepository = gaSnapshotRepository;
        this.accessControlService = accessControlService;
        this.aiProvider = aiProvider;
        this.generationGuard = generationGuard;
        this.auditService = auditService;
    }

    /**
     * Reads the organization's stored recommendations.
     *
     * <p>This is a <b>pure read</b>: it never creates records and never calls the
     * AI provider. Generation is an explicit, authorized action performed
     * through {@code POST /ai/recommendations/generate}. Generating inside a GET
     * made the endpoint non-idempotent, uncacheable, and able to spend provider
     * quota (and write business data) from a harmless-looking page view.</p>
     */
    @Transactional(readOnly = true)
    public PageResponse<AiRecommendationResponse> getRecommendations(
            UUID actorUserId,
            UUID organizationId,
            RecommendationStatus status,
            Pageable pageable) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.ORG_VIEW);

        Page<AiRecommendation> page = (status != null)
                ? recommendationRepository.findByOrganizationIdAndStatusOrderByCreatedAtDesc(organizationId, status, pageable)
                : recommendationRepository.findByOrganizationIdOrderByCreatedAtDesc(organizationId, pageable);

        return PageResponse.from(page.map(AiRecommendationResponse::from));
    }

    /**
     * Generates a fresh batch of recommendations.
     *
     * <p>Guarded by {@link AiGenerationGuard}: one generation per organization
     * at a time, and a bounded hourly budget per organization. Failures are
     * recorded in the audit trail so a provider outage is visible instead of
     * silent.</p>
     */
    @Transactional
    public List<AiRecommendationResponse> generateRecommendations(UUID actorUserId, UUID organizationId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.ORG_VIEW);

        if (generationGuard.isRateLimited(organizationId)) {
            throw new TooManyRequestsException("Recommendation generation is limited to "
                    + generationGuard.maxGenerationsPerHour()
                    + " times per hour. Please try again later.");
        }
        if (!generationGuard.tryAcquire(organizationId)) {
            throw new TooManyRequestsException(
                    "A recommendation generation is already running for this workspace. Please wait for it to finish.");
        }

        try {
            List<AiRecommendation> created = generateRecommendationsInternal(organizationId);
            auditService.record(actorUserId, organizationId, AuditAction.AI_RECOMMENDATIONS_GENERATED,
                    "ai_recommendations", organizationId,
                    Map.of("count", created.size()));
            return created.stream().map(AiRecommendationResponse::from).toList();
        } catch (RuntimeException e) {
            log.warn("AI recommendation generation failed for organization {}: {}", organizationId, e.getMessage());
            try {
                auditService.record(actorUserId, organizationId, AuditAction.AI_GENERATION_FAILED,
                        "ai_recommendations", organizationId,
                        Map.of("reason", e.getClass().getSimpleName()));
            } catch (RuntimeException auditFailure) {
                log.warn("Could not record the AI generation failure: {}", auditFailure.getMessage());
            }
            throw e;
        } finally {
            generationGuard.release(organizationId);
        }
    }

    @Transactional
    public AiRecommendationResponse updateStatus(
            UUID actorUserId,
            UUID organizationId,
            UUID recommendationId,
            RecommendationStatus newStatus) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.ORG_UPDATE);

        AiRecommendation rec = recommendationRepository.findByIdAndOrganizationId(recommendationId, organizationId)
                .orElseThrow(() -> new NotFoundException("Recommendation not found: " + recommendationId));

        rec.setStatus(newStatus);
        rec.setUpdatedAt(Instant.now());
        AiRecommendation saved = recommendationRepository.save(rec);

        return AiRecommendationResponse.from(saved);
    }

    @Transactional
    public ChatbotConfigResponse getChatbotConfig(UUID actorUserId, UUID organizationId) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.ORG_VIEW);

        ChatbotConfig config = chatbotConfigRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    ChatbotConfig def = new ChatbotConfig();
                    def.setOrganizationId(organizationId);
                    def.setBotName("YemomBizGrow Assistant");
                    def.setGreetingMessage("Selam! Welcome to our website. How can we help your business today?");
                    def.setPrimaryColor("#0f766e");
                    def.setEnabled(true);
                    return chatbotConfigRepository.save(def);
                });

        return ChatbotConfigResponse.from(config);
    }

    @Transactional
    public ChatbotConfigResponse updateChatbotConfig(
            UUID actorUserId,
            UUID organizationId,
            ChatbotConfigRequest request) {
        accessControlService.requirePermission(actorUserId, organizationId, Permission.ORG_UPDATE);

        ChatbotConfig config = chatbotConfigRepository.findByOrganizationId(organizationId)
                .orElseGet(() -> {
                    ChatbotConfig c = new ChatbotConfig();
                    c.setOrganizationId(organizationId);
                    return c;
                });

        config.setBotName(request.botName());
        config.setGreetingMessage(request.greetingMessage());
        config.setPromptInstructions(request.promptInstructions());
        config.setPrimaryColor(request.primaryColor());
        config.setFaqItems(request.faqItems());
        config.setEnabled(request.isEnabled());
        config.setUpdatedAt(Instant.now());

        ChatbotConfig saved = chatbotConfigRepository.save(config);
        return ChatbotConfigResponse.from(saved);
    }

    @Transactional
    public PublicChatMessageResponse handlePublicChat(String orgSlug, PublicChatMessageRequest request) {
        return handlePublicChat(orgSlug, request, null);
    }

    @Transactional
    public PublicChatMessageResponse handlePublicChat(String orgSlug, PublicChatMessageRequest request, String clientIp) {
        Organization organization = organizationRepository.findBySlug(orgSlug)
                .orElseThrow(() -> new NotFoundException("Organization not found: " + orgSlug));

        ChatbotConfig config = chatbotConfigRepository.findByOrganizationId(organization.getId())
                .orElseGet(() -> {
                    ChatbotConfig def = new ChatbotConfig();
                    def.setOrganizationId(organization.getId());
                    return def;
                });

        if (!config.isEnabled()) {
            throw new BadRequestException("Chatbot is currently disabled for this organization");
        }

        // ---- Layered rate limiting (§4): cannot be bypassed by session rotation ----
        // sessionId is caller-controlled; session-only limits are insufficient.
        // Limits are applied atomically in Redis where available with a safe
        // bounded in-process fallback; no personal info / full content logged.
        String sessionKey = request.sessionId().toString();
        String ipKey = (clientIp == null || clientIp.isBlank()) ? "unknown" : clientIp.trim();
        // Missing session id is rejected by bean validation; still require non-null here.
        if (request.sessionId() == null) {
            throw new BadRequestException("Session ID is required");
        }
        // Per-IP limit (session rotation cannot bypass). Unknown IP bucketed together.
        if (generationGuard.publicChatRateLimited("ip:" + ipKey, 30, 60)) {
            throw new BadRequestException("Rate limit exceeded for this client");
        }
        // Per-session limit.
        if (generationGuard.publicChatRateLimited("session:" + sessionKey, 5, 60)) {
            throw new BadRequestException("Rate limit exceeded: too many messages per minute");
        }
        // Per-organization limit (public widget cannot exhaust a provider account).
        if (generationGuard.publicChatRateLimited("org:" + organization.getId(), 120, 60)) {
            throw new BadRequestException("Rate limit exceeded for this organization");
        }

        // Find or create conversation
        ChatbotConversation conversation = conversationRepository
                .findByOrganizationIdAndSessionId(organization.getId(), sessionKey)
                .orElseGet(() -> {
                    ChatbotConversation conv = new ChatbotConversation();
                    conv.setOrganizationId(organization.getId());
                    conv.setSessionId(sessionKey);
                    return conv;
                });

        if (request.visitorName() != null && !request.visitorName().isBlank()) {
            conversation.setVisitorName(request.visitorName().trim());
        }
        if (request.visitorEmail() != null && !request.visitorEmail().isBlank()) {
            conversation.setVisitorEmail(request.visitorEmail().trim().toLowerCase());
        }
        if (request.visitorPhone() != null && !request.visitorPhone().isBlank()) {
            conversation.setVisitorPhone(request.visitorPhone().trim());
        }
        conversation.setUpdatedAt(Instant.now());

        // Secondary persisted checks (defense in depth), before mutating.
        // (a) caller-supplied session id
        long recentBySession = messageRepository.countByConversationIdAndCreatedAtAfter(
                request.sessionId(), Instant.now().minusSeconds(60)
        );
        if (recentBySession >= 5) {
            throw new BadRequestException("Rate limit exceeded: too many messages per minute");
        }
        // (b) real conversation id for an existing persisted conversation
        if (conversation.getId() != null) {
            long recentCount = messageRepository.countByConversationIdAndCreatedAtAfter(
                    conversation.getId(), Instant.now().minusSeconds(60)
            );
            if (recentCount >= 5) {
                throw new BadRequestException("Rate limit exceeded: too many messages per minute");
            }
        }

        ChatbotConversation savedConv = conversationRepository.save(conversation);

        // Record User Message
        ChatbotMessage userMsg = new ChatbotMessage();
        userMsg.setConversationId(savedConv.getId());
        userMsg.setRole("USER");
        userMsg.setContent(request.message());
        messageRepository.save(userMsg);

        // Fetch bounded history (last 10 messages max to prevent unbounded context)
        List<ChatbotMessage> history = new ArrayList<>(
                messageRepository.findTop10ByConversationIdOrderByCreatedAtDesc(savedConv.getId())
        );
        Collections.reverse(history);

        // Build context including FAQs from config
        StringBuilder faqContext = new StringBuilder();
        if (config.getFaqItems() != null && !config.getFaqItems().isEmpty()) {
            for (Map<String, Object> faq : config.getFaqItems()) {
                faqContext.append("FAQ: ").append(faq).append("\n\n");
            }
        }

        // Prepare message history for AI prompt
        StringBuilder historyText = new StringBuilder();
        for (ChatbotMessage msg : history) {
            historyText.append(msg.getRole()).append(": ").append(msg.getContent()).append("\n");
        }

        // Generate AI reply with FAQ context and bounded history
        String replyText = aiProvider.generateChatReply(config, organization, history, request.message(), faqContext.toString());

        // Record Assistant Message
        ChatbotMessage assistantMsg = new ChatbotMessage();
        assistantMsg.setConversationId(savedConv.getId());
        assistantMsg.setRole("ASSISTANT");
        assistantMsg.setContent(replyText);
        ChatbotMessage savedReply = messageRepository.save(assistantMsg);

        // Auto-create lead if visitor provided contact info AND name
        // Deduplicate by email OR phone (not email only)
        boolean hasContact = (conversation.getVisitorEmail() != null && !conversation.getVisitorEmail().isBlank())
                || (conversation.getVisitorPhone() != null && !conversation.getVisitorPhone().isBlank());
        boolean hasName = conversation.getVisitorName() != null && !conversation.getVisitorName().isBlank();

        if (hasContact && hasName) {
            // Check deduplication by email
            boolean emailExists = leadRepository.findByOrganizationIdAndEmailIgnoreCase(
                    organization.getId(), conversation.getVisitorEmail()).isPresent();
            // Also check deduplication by phone
            boolean phoneExists = leadRepository.findByOrganizationIdAndPhoneNumberIgnoreCase(
                    organization.getId(), conversation.getVisitorPhone()).isPresent();

            if (!emailExists && !phoneExists) {
                Lead lead = new Lead();
                lead.setOrganizationId(organization.getId());
                lead.setFirstName(conversation.getVisitorName());
                lead.setEmail(conversation.getVisitorEmail());
                lead.setPhoneNumber(conversation.getVisitorPhone());
                lead.setSource(LeadSource.CHATBOT);
                lead.setStage(LeadStage.NEW);
                lead.setStatus(LeadStatus.ACTIVE);
                lead.setNotes("Captured via AI website chatbot conversation session: " + request.sessionId());
                leadRepository.save(lead);
            }
        }

        return new PublicChatMessageResponse("ASSISTANT", savedReply.getContent(), savedReply.getCreatedAt());
    }

    private List<AiRecommendation> generateRecommendationsInternal(UUID organizationId) {
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new NotFoundException("Organization not found: " + organizationId));

        List<Website> websites = websiteRepository.findTop5ByOrganizationIdOrderByCreatedAtDesc(organizationId);

        Optional<SeoAudit> latestAudit = Optional.empty();
        if (!websites.isEmpty()) {
            latestAudit = seoAuditRepository
                    .findFirstByOrganizationIdAndWebsiteIdAndStatusIn(
                            organizationId,
                            websites.get(0).getId(),
                            List.of(SeoAuditStatus.COMPLETED));
        }

        long totalLeads = leadRepository.countByOrganizationIdAndStatus(organizationId, LeadStatus.ACTIVE);
        long wonLeads = leadRepository.countByOrganizationIdAndStage(organizationId, LeadStage.WON);

        AnalyticsTotals totals = gaSnapshotRepository.aggregateTotals(
                organizationId,
                null,
                LocalDate.now().minusDays(30),
                LocalDate.now());

        List<AiRecommendation> generated = aiProvider.generateRecommendations(
                organization,
                websites,
                latestAudit,
                totalLeads,
                wonLeads,
                totals);

        return recommendationRepository.saveAll(generated);
    }
}
