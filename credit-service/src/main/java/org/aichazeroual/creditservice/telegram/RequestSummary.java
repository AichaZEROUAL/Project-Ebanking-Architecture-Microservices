package org.aichazeroual.creditservice.telegram;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What the bot can tell a customer about one of its own requests. It deliberately holds nothing about who owns the
 * request: only the requests of the customer linked to the Telegram account are ever returned.
 */
public record RequestSummary(
        String reference,
        BigDecimal amount,
        int durationMonths,
        CreditStatus status,
        Channel channel,
        Instant submittedAt,
        Instant decidedAt,
        String decisionReason) {

    public static RequestSummary from(CreditRequest r) {
        return new RequestSummary(r.getReference(), r.getAmount(), r.getDurationMonths(), r.getStatus(), r.getChannel(),
                r.getSubmittedAt(), r.getDecidedAt(), r.getDecisionReason());
    }
}
