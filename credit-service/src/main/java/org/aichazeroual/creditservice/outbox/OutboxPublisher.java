package org.aichazeroual.creditservice.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Sends the recorded events to Kafka, after the database transaction that created them has committed.
 * The key of each message is the reference of the credit request.
 *
 * <p>If Kafka is not available the events stay in the table and are sent later, in the same order: a Kafka
 * outage never loses an event and never prevents a request from being registered. Delivery is "at least once":
 * a crash between the send and the update of the table sends the event again, which is why every event has a
 * unique {@code eventId} that the consumers use to ignore duplicates.
 */
@Component
public class OutboxPublisher {
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final Duration retryDelay;
    private Instant retryNotBefore = Instant.MIN;
    private boolean kafkaDown = false;

    public OutboxPublisher(OutboxEventRepository repository, KafkaTemplate<String, String> kafka, Clock clock,
                           @Value("${app.outbox.retry-delay-ms:5000}") long retryDelayMs) {
        this.repository = repository;
        this.kafka = kafka;
        this.clock = clock;
        this.retryDelay = Duration.ofMillis(retryDelayMs);
    }

    @Scheduled(initialDelayString = "${app.outbox.initial-delay-ms:2000}", fixedDelayString = "${app.outbox.poll-delay-ms:500}")
    public synchronized void publishPending() {
        if (clock.instant().isBefore(retryNotBefore)) {
            return;
        }
        List<OutboxEvent> pending = repository.findTop100ByPublishedAtIsNullOrderByIdAsc();
        int sent = 0;
        for (OutboxEvent event : pending) {
            try {
                kafka.send(event.getTopic(), event.getMessageKey(), event.getPayload()).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                // stop here: the next events must not overtake this one
                if (!kafkaDown) {
                    log.warn("Kafka is not available, {} event(s) wait in the outbox and will be sent later ({})",
                            pending.size() - sent, e.getClass().getSimpleName());
                }
                kafkaDown = true;
                retryNotBefore = clock.instant().plus(retryDelay);
                return;
            }
            event.markPublished(clock.instant());
            repository.save(event);
            sent++;
        }
        if (sent > 0 && kafkaDown) {
            log.info("Kafka is available again: {} waiting event(s) sent", sent);
        }
        if (sent > 0) {
            kafkaDown = false;
        }
    }
}
