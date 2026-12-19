package org.aichazeroual.creditservice.outbox;

import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.events.CreditRequestCreatedEvent;
import org.aichazeroual.creditservice.events.CreditRequestDecidedEvent;
import org.aichazeroual.creditservice.events.Topics;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.util.UUID;

/**
 * Records the credit events in the outbox table. It must be called inside the transaction that registers
 * or decides the request (MANDATORY): the event is then committed with the change, never without it.
 */
@Component
public class OutboxRecorder {
    private final OutboxEventRepository repository;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxRecorder(OutboxEventRepository repository, JsonMapper json, Clock clock) {
        this.repository = repository;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordCreated(CreditRequest r) {
        CreditRequestCreatedEvent event = new CreditRequestCreatedEvent(newEventId(), CreditRequestCreatedEvent.TYPE,
                r.getSubmittedAt(), r.getReference(), r.getRequesterId(), r.getRequesterUsername(), r.getAmount(),
                r.getDurationMonths(), r.getChannel(), r.getStatus());
        store(Topics.CREATED, r.getReference(), event.eventId(), event);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordDecided(CreditRequest r) {
        CreditRequestDecidedEvent event = new CreditRequestDecidedEvent(newEventId(), CreditRequestDecidedEvent.TYPE,
                r.getDecidedAt(), r.getReference(), r.getRequesterId(), r.getRequesterUsername(), r.getAmount(),
                r.getDurationMonths(), r.getChannel(), r.getStatus(), r.getDecisionReason(), r.getDecidedBy());
        store(Topics.DECIDED, r.getReference(), event.eventId(), event);
    }

    private void store(String topic, String key, String eventId, Object event) {
        repository.save(new OutboxEvent(eventId, topic, key, json.writeValueAsString(event), clock.instant()));
    }

    private static String newEventId() {
        return UUID.randomUUID().toString();
    }
}
