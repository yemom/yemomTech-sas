package com.YemomBizGrow.billing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Bounded retry + reconciliation for payments left in a recoverable state
 * after a TEMPORARY provider error. Never turns a transient error into a
 * definitive FAILED; definitive failure only when Chapa says so. Idempotent.
 */
@Service
public class PaymentReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconciliationService.class);
    /** Bounded retry attempts before leaving REQUIRES_RECONCILIATION for manual review. */
    private static final int MAX_RETRIES = 8;

    private final PaymentTransactionRepository transactionRepository;
    private final BillingService billingService;

    public PaymentReconciliationService(PaymentTransactionRepository transactionRepository, BillingService billingService) {
        this.transactionRepository = transactionRepository;
        this.billingService = billingService;
    }

    @Scheduled(fixedDelayString = "${bizgrow.billing.reconciliation-ms:120000}", initialDelayString = "120000")
    public void reconcile() {
        transactionRepository.findByStatusAndRetryCountLessThan(PaymentStatus.REQUIRES_RECONCILIATION, MAX_RETRIES)
                .forEach(tx -> {
                    try {
                        billingService.reconcileTransaction(tx.getTxRef());
                    } catch (Exception e) {
                        log.warn("Reconciliation attempt failed for txRef {}: {}", tx.getTxRef(), e.getMessage());
                    }
                });
    }
}
