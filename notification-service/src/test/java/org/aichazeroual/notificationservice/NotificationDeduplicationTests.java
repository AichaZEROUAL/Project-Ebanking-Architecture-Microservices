package org.aichazeroual.notificationservice;

import org.aichazeroual.notificationservice.kafka.CreditDecisionListener;
import org.aichazeroual.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The rule of the subject: the same event received several times creates one notification only. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notif-dedup-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@ActiveProfiles("test")
class NotificationDeduplicationTests {

    @Autowired CreditDecisionListener listener;
    @Autowired NotificationRepository notifications;

    @BeforeEach
    void clean() {
        notifications.deleteAll();
    }

    @Test
    void theSameEventReceivedThreeTimes_createsOneNotification() {
        String event = EventSamples.decided("event-1", "CR-AAAAAAAA", "sub-client1", "ACCEPTED", "Sufficient income");

        listener.onDecision(event);
        listener.onDecision(event);   // replayed
        listener.onDecision(event);   // delivered again by Kafka

        assertEquals(1, notifications.count());
        var n = notifications.findAll().get(0);
        assertEquals("event-1", n.getEventId());
        assertEquals("CR-AAAAAAAA", n.getReference());
        assertEquals("sub-client1", n.getRecipientId());
        assertEquals("ACCEPTED", n.getDecision());
        assertEquals("Sufficient income", n.getReason());
        assertEquals("advisor1", n.getDecidedBy());
        assertEquals(24, n.getDurationMonths());
        assertEquals(false, n.isRead());
    }

    @Test
    void differentEvents_createDifferentNotifications() {
        listener.onDecision(EventSamples.decided("event-1", "CR-AAAAAAAA", "sub-client1", "ACCEPTED", "ok"));
        listener.onDecision(EventSamples.decided("event-2", "CR-BBBBBBBB", "sub-client1", "REFUSED", "no"));

        assertEquals(2, notifications.count());
    }

    @Test
    void twoConsumersHandlingTheSameEventAtTheSameTime_createOneNotification() throws Exception {
        String event = EventSamples.decided("event-race", "CR-RACE0001", "sub-client1", "ACCEPTED", "ok");
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                start.await();
                // the listener never fails for a duplicate: the unique constraint is the last line of defence
                assertDoesNotThrow(() -> listener.onDecision(event));
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        pool.awaitTermination(30, TimeUnit.SECONDS);

        assertEquals(1, notifications.count());
    }

    @Test
    void anUnreadableMessage_isSkipped_withoutBlockingTheNextOnes() {
        assertDoesNotThrow(() -> listener.onDecision("this is not json"));
        assertDoesNotThrow(() -> listener.onDecision("{\"eventId\":"));
        assertDoesNotThrow(() -> listener.onDecision(""));
        assertEquals(0, notifications.count());

        listener.onDecision(EventSamples.decided("event-ok", "CR-OK000001", "sub-client1", "ACCEPTED", "ok"));
        assertEquals(1, notifications.count());
    }

    @Test
    void anIncompleteOrForeignEvent_isIgnored() {
        // not a decision event
        listener.onDecision("{\"eventId\":\"e\",\"eventType\":\"CREDIT_REQUEST_CREATED\",\"reference\":\"CR-1\",\"requesterId\":\"s\",\"decision\":\"ACCEPTED\"}");
        // no eventId, no recipient
        listener.onDecision("{\"eventType\":\"CREDIT_REQUEST_DECIDED\",\"reference\":\"CR-1\",\"requesterId\":\"s\",\"decision\":\"ACCEPTED\"}");
        listener.onDecision("{\"eventId\":\"e\",\"eventType\":\"CREDIT_REQUEST_DECIDED\",\"reference\":\"CR-1\",\"decision\":\"ACCEPTED\"}");

        assertEquals(0, notifications.count());
    }

    @Test
    void unknownFieldsInTheEventAreTolerated() {
        listener.onDecision("""
                {"eventId":"e-future","eventType":"CREDIT_REQUEST_DECIDED","reference":"CR-FUT00001","requesterId":"sub-client1",
                 "decision":"ACCEPTED","amount":10,"durationMonths":6,"aNewField":"added by a later version"}""");

        assertEquals(1, notifications.count());
    }
}
