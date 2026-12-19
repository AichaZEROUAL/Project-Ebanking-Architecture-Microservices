package org.aichazeroual.notificationservice;

import org.aichazeroual.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The consumer against a real (embedded) Kafka broker: messages are read, duplicates are ignored. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notif-kafka-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false",
        "spring.kafka.consumer.group-id=notification-service-test"
})
@EmbeddedKafka(partitions = 1, topics = "credit.request.decided", bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@DirtiesContext
class NotificationKafkaIntegrationTests {

    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired NotificationRepository notifications;

    @Test
    void theSameEventPublishedTwice_createsOneNotification_andABadMessageDoesNotBlockTheTopic() throws Exception {
        String reference = "CR-KAFKA001";
        String decided = EventSamples.decided("kafka-event-1", reference, "sub-client1", "ACCEPTED", "Sufficient income");

        kafka.send("credit.request.decided", reference, "garbage that is not json").get();   // poison message first
        kafka.send("credit.request.decided", reference, decided).get();
        kafka.send("credit.request.decided", reference, decided).get();                       // the same event again (replay)
        String other = EventSamples.decided("kafka-event-2", "CR-KAFKA002", "sub-client2", "REFUSED", "Debt ratio too high");
        kafka.send("credit.request.decided", "CR-KAFKA002", other).get();

        // both distinct events are read, which also proves the duplicate and the bad message have been passed
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertEquals(2, notifications.count()));
        Thread.sleep(1000);
        assertEquals(2, notifications.count());
        assertEquals(1, notifications.findByRecipientIdOrderByCreatedAtDescIdDesc("sub-client1").size());
        assertEquals(1, notifications.findByRecipientIdOrderByCreatedAtDescIdDesc("sub-client2").size());
    }
}
