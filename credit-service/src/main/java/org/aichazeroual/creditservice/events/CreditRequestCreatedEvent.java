package org.aichazeroual.creditservice.events;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A credit request was registered (from Angular or from Telegram).
 *
 * @param eventId unique identifier of this event: a consumer that receives it twice must treat it once
 */
public record CreditRequestCreatedEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        String reference,
        String requesterId,
        String requesterUsername,
        BigDecimal amount,
        int durationMonths,
        Channel channel,
        CreditStatus status) {

    public static final String TYPE = "CREDIT_REQUEST_CREATED";
}
