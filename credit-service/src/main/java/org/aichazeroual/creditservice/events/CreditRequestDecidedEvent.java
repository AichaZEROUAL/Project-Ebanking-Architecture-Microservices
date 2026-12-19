package org.aichazeroual.creditservice.events;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The advisor accepted or refused a credit request.
 *
 * @param eventId  unique identifier of this event
 * @param decision ACCEPTED or REFUSED
 */
public record CreditRequestDecidedEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        String reference,
        String requesterId,
        String requesterUsername,
        BigDecimal amount,
        int durationMonths,
        Channel channel,
        CreditStatus decision,
        String reason,
        String decidedBy) {

    public static final String TYPE = "CREDIT_REQUEST_DECIDED";
}
