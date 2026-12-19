package org.aichazeroual.notificationservice;

/** JSON of the events as credit-service publishes them. */
final class EventSamples {
    private EventSamples() {
    }

    static String decided(String eventId, String reference, String requesterId, String decision, String reason) {
        return """
                {"eventId":"%s","eventType":"CREDIT_REQUEST_DECIDED","occurredAt":"2026-12-21T17:07:39.533263200Z",
                 "reference":"%s","requesterId":"%s","requesterUsername":"client1","amount":25000.00,"durationMonths":24,
                 "channel":"ANGULAR","decision":"%s","reason":"%s","decidedBy":"advisor1"}"""
                .formatted(eventId, reference, requesterId, decision, reason);
    }
}
