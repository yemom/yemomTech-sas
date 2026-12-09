package com.YemomBizGrow.common.email;

import com.YemomBizGrow.common.config.AppProperties;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Durable transactional email outbox service.
 *
 * <p>Callers enqueue email events inside their business transaction
 * ({@code Propagation.REQUIRED}), guaranteeing that no committed business
 * operation silently loses its notification email. A background worker
 * claims due rows using {@code FOR UPDATE SKIP LOCKED}, sends via SMTP,
 * and applies exponential backoff with jitter before dead-lettering.</p>
 */
@Service
public class EmailOutboxService {

    private static final Logger log = LoggerFactory.getLogger(EmailOutboxService.class);
    private static final int MAX_ERROR_LENGTH = 500;
    private static final long BASE_BACKOFF_SECONDS = 15L;

    private final EmailOutboxRepository repository;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final AppProperties properties;
    private final String mailHost;
    private final String fromAddress;

    public EmailOutboxService(
            EmailOutboxRepository repository,
            ObjectProvider<JavaMailSender> mailSenderProvider,
            AppProperties properties,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.mail.from-address:no-reply@yemombizgrow.com}") String fromAddress) {
        this.repository = repository;
        this.mailSenderProvider = mailSenderProvider;
        this.properties = properties;
        this.mailHost = mailHost != null ? mailHost.trim() : "";
        this.fromAddress = fromAddress != null ? fromAddress.trim() : "no-reply@yemombizgrow.com";
    }

    public boolean isSmtpConfigured() {
        return !mailHost.isBlank() && mailSenderProvider.getIfAvailable() != null;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public EmailOutbox enqueue(
            UUID organizationId,
            String eventType,
            String recipient,
            String subject,
            String templateId,
            String bodyHtml,
            String idempotencyKey) {

        var existing = repository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        EmailOutbox outbox = new EmailOutbox();
        outbox.setOrganizationId(organizationId);
        outbox.setEventType(eventType);
        outbox.setRecipient(recipient);
        outbox.setSubject(subject);
        outbox.setTemplateId(templateId);
        outbox.setBodyHtml(bodyHtml);
        outbox.setIdempotencyKey(idempotencyKey);
        outbox.setStatus(EmailOutboxStatus.PENDING);
        outbox.setNextRetryAt(Instant.now());

        try {
            return repository.saveAndFlush(outbox);
        } catch (DataIntegrityViolationException dup) {
            return repository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> dup);
        }
    }

    @Transactional
    public int recoverStaleLocks(int staleMinutes) {
        Instant staleBefore = Instant.now().minusSeconds(staleMinutes * 60L);
        int recovered = repository.recoverStaleProcessing(staleBefore);
        if (recovered > 0) {
            log.warn("Recovered {} stale PROCESSING email outbox rows", recovered);
        }
        return recovered;
    }

    @Transactional
    public List<UUID> claimDueBatch(int batchSize) {
        Instant now = Instant.now();
        List<EmailOutbox> due = repository.findDueForUpdateSkipLocked(now, batchSize);
        for (EmailOutbox item : due) {
            item.setStatus(EmailOutboxStatus.PROCESSING);
            item.setLockedAt(now);
            item.setAttemptCount(item.getAttemptCount() + 1);
        }
        repository.saveAll(due);
        return due.stream().map(EmailOutbox::getId).toList();
    }

    @Transactional
    public void processClaimedItem(UUID outboxId) {
        EmailOutbox item = repository.findById(outboxId).orElse(null);
        if (item == null || item.getStatus() != EmailOutboxStatus.PROCESSING) {
            return;
        }

        if (!isSmtpConfigured()) {
            if (properties != null && properties.getSecurity() != null
                    && properties.getSecurity().getInvitation().isExposeDevToken()) {
                log.info("[DEV-OUTBOX] Email eventType='{}' to='{}' subject='{}'",
                        item.getEventType(), item.getRecipient(), item.getSubject());
            } else {
                log.info("Email outbox processed (SMTP not configured): eventType='{}' to='{}'",
                        item.getEventType(), item.getRecipient());
            }
            markSent(item);
            return;
        }

        try {
            JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
            if (mailSender == null) {
                throw new IllegalStateException("JavaMailSender bean unavailable");
            }
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(fromAddress, "YemomBizGrow");
            helper.setTo(item.getRecipient());
            helper.setSubject(item.getSubject());
            helper.setText(item.getBodyHtml(), true);

            mailSender.send(message);
            markSent(item);
            log.info("SMTP email sent from outbox: id={} type='{}' to='{}'",
                    item.getId(), item.getEventType(), item.getRecipient());
        } catch (Exception ex) {
            handleFailure(item, ex);
        }
    }

    private void markSent(EmailOutbox item) {
        item.setStatus(EmailOutboxStatus.SENT);
        item.setLockedAt(null);
        item.setLastError(null);
        item.setSentAt(Instant.now());
        repository.save(item);
    }

    private void handleFailure(EmailOutbox item, Exception ex) {
        String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
        if (msg.length() > MAX_ERROR_LENGTH) {
            msg = msg.substring(0, MAX_ERROR_LENGTH);
        }
        item.setLockedAt(null);
        item.setLastError(msg);

        if (item.getAttemptCount() >= item.getMaxAttempts()) {
            item.setStatus(EmailOutboxStatus.DEAD_LETTER);
            log.error("Email outbox moved to DEAD_LETTER after {} attempts: id={} type='{}' error={}",
                    item.getAttemptCount(), item.getId(), item.getEventType(), msg);
        } else {
            item.setStatus(EmailOutboxStatus.FAILED);
            long expSeconds = BASE_BACKOFF_SECONDS * (1L << Math.min(item.getAttemptCount() - 1, 6));
            long jitter = ThreadLocalRandom.current().nextLong(0, Math.max(2L, expSeconds / 4));
            item.setNextRetryAt(Instant.now().plusSeconds(expSeconds + jitter));
            log.warn("Email outbox delivery failed (attempt {}/{}), retry at {}: id={} error={}",
                    item.getAttemptCount(), item.getMaxAttempts(), item.getNextRetryAt(), item.getId(), msg);
        }
        repository.save(item);
    }
}
