package com.YemomBizGrow.common.email;

import com.YemomBizGrow.common.config.AppProperties;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailOutboxServiceTest {

    @Mock private EmailOutboxRepository repository;
    @Mock private ObjectProvider<JavaMailSender> mailSenderProvider;
    @Mock private JavaMailSender mailSender;

    private EmailOutboxService service;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        service = new EmailOutboxService(repository, mailSenderProvider, props, "smtp.example.et", "no-reply@yemombizgrow.com");
    }

    @Test
    void enqueueIsIdempotentOnIdempotencyKey() {
        EmailOutbox existing = new EmailOutbox();
        existing.setId(UUID.randomUUID());
        existing.setIdempotencyKey("key-123");

        when(repository.findByIdempotencyKey("key-123")).thenReturn(Optional.of(existing));

        EmailOutbox result = service.enqueue(
                null, "VERIFICATION", "user@example.et", "Verify", "verification", "<p>Hi</p>", "key-123");
        assertThat(result.getId()).isEqualTo(existing.getId());
    }

    @Test
    void processClaimedItemMarksSentOnSmtpSuccess() {
        UUID id = UUID.randomUUID();
        EmailOutbox item = new EmailOutbox();
        item.setId(id);
        item.setEventType("VERIFICATION");
        item.setRecipient("user@example.et");
        item.setSubject("Verify");
        item.setBodyHtml("<p>Verify</p>");
        item.setStatus(EmailOutboxStatus.PROCESSING);
        item.setAttemptCount(1);

        when(repository.findById(id)).thenReturn(Optional.of(item));
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.processClaimedItem(id);

        verify(mailSender).send(any(MimeMessage.class));
        assertThat(item.getStatus()).isEqualTo(EmailOutboxStatus.SENT);
        assertThat(item.getSentAt()).isNotNull();
        assertThat(item.getLockedAt()).isNull();
    }

    @Test
    void processClaimedItemAppliesBackoffAndDeadLettersAtMaxAttempts() {
        UUID id = UUID.randomUUID();
        EmailOutbox item = new EmailOutbox();
        item.setId(id);
        item.setEventType("PASSWORD_RESET");
        item.setRecipient("user@example.et");
        item.setSubject("Reset");
        item.setBodyHtml("<p>Reset</p>");
        item.setStatus(EmailOutboxStatus.PROCESSING);
        item.setAttemptCount(1);
        item.setMaxAttempts(3);

        when(repository.findById(id)).thenReturn(Optional.of(item));
        when(mailSenderProvider.getIfAvailable()).thenReturn(mailSender);
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        doThrow(new MailSendException("SMTP 421 temporary failure")).when(mailSender).send(any(MimeMessage.class));
        when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Instant before = Instant.now();
        service.processClaimedItem(id);
        assertThat(item.getStatus()).isEqualTo(EmailOutboxStatus.FAILED);
        assertThat(item.getNextRetryAt()).isAfter(before);
        assertThat(item.getLastError()).contains("SMTP 421");

        // Final attempt -> DEAD_LETTER
        item.setStatus(EmailOutboxStatus.PROCESSING);
        item.setAttemptCount(3);
        service.processClaimedItem(id);
        assertThat(item.getStatus()).isEqualTo(EmailOutboxStatus.DEAD_LETTER);
    }

    @Test
    void claimDueBatchTransitionsToProcessingAndIncrementsAttemptCount() {
        EmailOutbox item = new EmailOutbox();
        item.setId(UUID.randomUUID());
        item.setStatus(EmailOutboxStatus.PENDING);
        item.setAttemptCount(0);

        when(repository.findDueForUpdateSkipLocked(any(), any(Integer.class))).thenReturn(List.of(item));

        List<UUID> claimed = service.claimDueBatch(10);
        assertThat(claimed).containsExactly(item.getId());
        assertThat(item.getStatus()).isEqualTo(EmailOutboxStatus.PROCESSING);
        assertThat(item.getAttemptCount()).isEqualTo(1);
        assertThat(item.getLockedAt()).isNotNull();
    }
}
