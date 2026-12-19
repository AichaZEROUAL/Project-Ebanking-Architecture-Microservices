package org.aichazeroual.creditservice.web;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record CreditRequestResponse(
        String reference,
        String requesterUsername,
        BigDecimal amount,
        int durationMonths,
        CreditStatus status,
        Channel channel,
        Instant submittedAt,
        Instant decidedAt,
        String decisionReason,
        String decidedBy) {

    public static CreditRequestResponse from(CreditRequest r) {
        return new CreditRequestResponse(r.getReference(), r.getRequesterUsername(), r.getAmount(),
                r.getDurationMonths(), r.getStatus(), r.getChannel(), r.getSubmittedAt(), r.getDecidedAt(),
                r.getDecisionReason(), r.getDecidedBy());
    }
}
