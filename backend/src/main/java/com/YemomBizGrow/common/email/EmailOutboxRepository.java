package com.YemomBizGrow.common.email;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EmailOutboxRepository extends JpaRepository<EmailOutbox, UUID> {

    Optional<EmailOutbox> findByIdempotencyKey(String idempotencyKey);

    long countByStatus(EmailOutboxStatus status);

    @Query(value = """
            SELECT * FROM email_outbox
            WHERE status IN ('PENDING', 'FAILED')
              AND next_retry_at <= :now
            ORDER BY next_retry_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<EmailOutbox> findDueForUpdateSkipLocked(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying
    @Query("""
            UPDATE EmailOutbox e
            SET e.status = CASE WHEN e.attemptCount >= e.maxAttempts
                                THEN com.YemomBizGrow.common.email.EmailOutboxStatus.DEAD_LETTER
                                ELSE com.YemomBizGrow.common.email.EmailOutboxStatus.FAILED END,
                e.lockedAt = NULL,
                e.lastError = 'Recovered from stale PROCESSING lock'
            WHERE e.status = com.YemomBizGrow.common.email.EmailOutboxStatus.PROCESSING
              AND e.lockedAt < :staleBefore
            """)
    int recoverStaleProcessing(@Param("staleBefore") Instant staleBefore);
}
