package com.YemomBizGrow.common.email;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Background worker polling {@link EmailOutboxService} for pending/retryable emails.
 */
@Component
public class EmailOutboxWorker {

    private static final int BATCH_SIZE = 20;
    private static final int STALE_LOCK_MINUTES = 5;

    private final EmailOutboxService outboxService;

    public EmailOutboxWorker(EmailOutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @Scheduled(fixedDelayString = "${bizgrow.mail.outbox-poll-ms:10000}", initialDelayString = "10000")
    public void pollAndSend() {
        outboxService.recoverStaleLocks(STALE_LOCK_MINUTES);
        List<UUID> claimed = outboxService.claimDueBatch(BATCH_SIZE);
        for (UUID id : claimed) {
            outboxService.processClaimedItem(id);
        }
    }
}
