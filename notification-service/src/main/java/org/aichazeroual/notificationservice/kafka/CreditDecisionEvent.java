package org.aichazeroual.notificationservice.kafka;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * The CREDIT_REQUEST_DECIDED event published by credit-service (only the fields used here: the contract is the
 * JSON message, so the two services do not share any class).
 */
public record CreditDecisionEvent(
        String eventId,
        String eventType,
        Instant occurredAt,
        String reference,
        String requesterId,
        String requesterUsername,
        BigDecimal amount,
        Integer durationMonths,
        String channel,
        String decision,
        String reason,
        String decidedBy) {

    public static final String TYPE = "CREDIT_REQUEST_DECIDED";
}
