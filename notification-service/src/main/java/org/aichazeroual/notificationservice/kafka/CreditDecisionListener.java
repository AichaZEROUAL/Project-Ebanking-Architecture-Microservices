package org.aichazeroual.notificationservice.kafka;

import org.aichazeroual.notificationservice.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes the decisions of the credit requests. The offset is committed once the message has been handled, so a
 * decision published while this service was stopped is processed when it starts again. A message delivered twice
 * (Kafka delivers "at least once", and an event can be replayed) creates only one notification.
 */
@Component
public class CreditDecisionListener {
    private static final Logger log = LoggerFactory.getLogger(CreditDecisionListener.class);

    private final NotificationService notifications;
    private final JsonMapper json;

    public CreditDecisionListener(NotificationService notifications, JsonMapper json) {
        this.notifications = notifications;
        this.json = json;
    }

    @KafkaListener(topics = "${app.kafka.decided-topic}")
    public void onDecision(String message) {
        CreditDecisionEvent event;
        try {
            event = json.readValue(message, CreditDecisionEvent.class);
        } catch (RuntimeException e) {
            // a message that can never be read must not block the topic: it is reported and skipped
            log.error("Unreadable message on the decisions topic, skipped: {}", e.getMessage());
            return;
        }
        if (!CreditDecisionEvent.TYPE.equals(event.eventType()) || isBlank(event.eventId())
                || isBlank(event.requesterId()) || isBlank(event.reference()) || isBlank(event.decision())) {
            log.error("Message ignored: not a complete {} event (eventId={})", CreditDecisionEvent.TYPE, event.eventId());
            return;
        }
        try {
            notifications.recordDecision(event);
        } catch (DataIntegrityViolationException duplicate) {
            log.info("Event {} was recorded concurrently: no second notification", event.eventId());
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
