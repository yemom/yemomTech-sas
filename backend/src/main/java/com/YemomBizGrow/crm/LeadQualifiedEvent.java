package com.YemomBizGrow.crm;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Published when a CRM lead legitimately transitions to {@link LeadStage#QUALIFIED}.
 */
public record LeadQualifiedEvent(
        UUID organizationId,
        UUID leadId,
        UUID campaignId,
        BigDecimal estimatedValueEtb
) {
}
