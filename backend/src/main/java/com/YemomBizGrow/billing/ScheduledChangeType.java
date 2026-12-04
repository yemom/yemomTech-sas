package com.YemomBizGrow.billing;

/** Kind of scheduled subscription change, applied at {@code scheduled_change_at}. */
public enum ScheduledChangeType {
    /** Move to a lower-paid tier at the end of the current paid period. */
    DOWNGRADE_PAID,
    /** Move to the Free tier at the end of the current paid period. */
    DOWNGRADE_TO_FREE,
    /** Upgrade scheduled for the end of the period (reserved). */
    UPGRADE_SCHEDULED
}
