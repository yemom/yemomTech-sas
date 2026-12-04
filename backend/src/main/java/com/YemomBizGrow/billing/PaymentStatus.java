package com.YemomBizGrow.billing;

public enum PaymentStatus {
    PENDING,
    /** provider request in flight / verifying (not terminal) */
    VERIFYING,
    SUCCESS,
    FAILED,
    /** temporary provider error/timeout; recoverable, NOT definitive failure */
    REQUIRES_RECONCILIATION,
    REFUNDED,
    CANCELLED
}