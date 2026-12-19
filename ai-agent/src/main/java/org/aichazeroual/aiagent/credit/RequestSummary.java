package org.aichazeroual.aiagent.credit;

import java.math.BigDecimal;
import java.time.Instant;

/** One credit request of the customer, as credit-service describes it to the bot. */
public record RequestSummary(
        String reference,
        BigDecimal amount,
        int durationMonths,
        String status,
        String channel,
        Instant submittedAt,
        Instant decidedAt,
        String decisionReason) {
}
