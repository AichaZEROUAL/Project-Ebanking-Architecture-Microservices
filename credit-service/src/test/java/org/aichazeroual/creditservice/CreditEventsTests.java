package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.events.Topics;
import org.aichazeroual.creditservice.outbox.OutboxEvent;
import org.aichazeroual.creditservice.outbox.OutboxEventRepository;
import org.aichazeroual.creditservice.outbox.OutboxPublisher;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The events published to Kafka: content, key, order, and what happens when Kafka is down.
 * The Kafka client is replaced by a mock, the database and the security are the real ones.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-events-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CreditEventsTests {

    @MockitoBean KafkaTemplate<String, String> kafka;
    @Autowired MockMvc mvc;
    @Autowired OutboxPublisher publisher;
    @Autowired OutboxEventRepository outbox;
    @Autowired CreditRequestRepository requests;
    @Autowired JsonMapper json;

    static RequestPostProcessor client() {
        return jwt().jwt(j -> j.subject("sub-client1").claim("preferred_username", "client1"))
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
    }

    static RequestPostProcessor advisor() {
        return jwt().jwt(j -> j.subject("sub-advisor1").claim("preferred_username", "advisor1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADVISOR"));
    }

    @BeforeEach
    void reset() {
        outbox.deleteAll();
        requests.deleteAll();
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
    }

    String file() throws Exception {
        String body = mvc.perform(post("/credit-requests").with(client()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25000,\"durationMonths\":24}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("reference").asString();
    }

    void decide(String reference, String decision, String reason) throws Exception {
        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"" + decision + "\",\"reason\":\"" + reason + "\"}")).andExpect(status().isOk());
    }

    @Test
    void filingARequestRecordsACreatedEvent_keyedByTheReference() throws Exception {
        String reference = file();

        List<OutboxEvent> events = outbox.findAll();
        assertEquals(1, events.size());
        OutboxEvent event = events.get(0);
        assertEquals(Topics.CREATED, event.getTopic());
        assertEquals(reference, event.getMessageKey());
        assertNull(event.getPublishedAt(), "recorded with the request, sent afterwards");

        JsonNode payload = json.readTree(event.getPayload());
        assertEquals(event.getEventId(), payload.get("eventId").asString());
        assertEquals("CREDIT_REQUEST_CREATED", payload.get("eventType").asString());
        assertEquals(reference, payload.get("reference").asString());
        assertEquals("client1", payload.get("requesterUsername").asString());
        assertEquals("sub-client1", payload.get("requesterId").asString());
        assertEquals("ANGULAR", payload.get("channel").asString());
        assertEquals("PENDING", payload.get("status").asString());
        assertEquals(24, payload.get("durationMonths").asInt());
        assertEquals(25000, payload.get("amount").asDouble());
        assertNotNull(payload.get("occurredAt").asString());
    }

    @Test
    void theEventIsSentToKafkaAfterwards_withTheReferenceAsKey() throws Exception {
        String reference = file();
        verify(kafka, never()).send(anyString(), anyString(), anyString());   // nothing sent by the request itself

        publisher.publishPending();

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafka).send(org.mockito.ArgumentMatchers.eq(Topics.CREATED), org.mockito.ArgumentMatchers.eq(reference), payload.capture());
        assertEquals(reference, json.readTree(payload.getValue()).get("reference").asString());
        assertNotNull(outbox.findAll().get(0).getPublishedAt());
        assertEquals(0, outbox.countByPublishedAtIsNull());

        publisher.publishPending();   // nothing left: the event is not sent twice
        verify(kafka, times(1)).send(anyString(), anyString(), anyString());
    }

    @Test
    void theDecisionRecordsASecondEvent_sentAfterTheFirst() throws Exception {
        String reference = file();
        decide(reference, "REFUSED", "Debt ratio too high");

        publisher.publishPending();

        InOrder order = inOrder(kafka);
        order.verify(kafka).send(org.mockito.ArgumentMatchers.eq(Topics.CREATED), org.mockito.ArgumentMatchers.eq(reference), anyString());
        ArgumentCaptor<String> decided = ArgumentCaptor.forClass(String.class);
        order.verify(kafka).send(org.mockito.ArgumentMatchers.eq(Topics.DECIDED), org.mockito.ArgumentMatchers.eq(reference), decided.capture());
        JsonNode payload = json.readTree(decided.getValue());
        assertEquals("CREDIT_REQUEST_DECIDED", payload.get("eventType").asString());
        assertEquals("REFUSED", payload.get("decision").asString());
        assertEquals("Debt ratio too high", payload.get("reason").asString());
        assertEquals("advisor1", payload.get("decidedBy").asString());
        assertEquals("client1", payload.get("requesterUsername").asString());
    }

    @Test
    void everyEventHasItsOwnUniqueId() throws Exception {
        String a = file();
        String b = file();
        decide(a, "ACCEPTED", "ok");
        decide(b, "REFUSED", "no");

        List<OutboxEvent> events = outbox.findAll();
        assertEquals(4, events.size());
        Set<String> ids = events.stream().map(OutboxEvent::getEventId).collect(Collectors.toSet());
        assertEquals(4, ids.size());
    }

    @Test
    void aRejectedCallPublishesNothing() throws Exception {
        String reference = file();
        decide(reference, "ACCEPTED", "ok");
        long before = outbox.count();

        // already decided (409), without reason (400), by a customer (403), invalid filing (400): no event
        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"REFUSED\",\"reason\":\"again\"}")).andExpect(status().isConflict());
        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"REFUSED\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/credit-requests/" + reference + "/decision").with(client()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"REFUSED\",\"reason\":\"me\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/credit-requests").with(client()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":-1,\"durationMonths\":12}")).andExpect(status().isBadRequest());

        assertEquals(before, outbox.count());
    }

    @Test
    void whenKafkaIsDown_theRequestIsStillRegistered_andTheEventIsSentLater_withoutLoss() throws Exception {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));

        String reference = file();                       // the customer is not affected by the outage
        assertEquals(1, requests.count());
        publisher.publishPending();                      // fails: the event stays in the outbox
        assertEquals(1, outbox.countByPublishedAtIsNull());
        assertNull(outbox.findAll().get(0).getPublishedAt());

        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        publisher.publishPending();                      // Kafka is back: the same event goes out

        assertEquals(0, outbox.countByPublishedAtIsNull());
        verify(kafka, org.mockito.Mockito.atLeastOnce())
                .send(org.mockito.ArgumentMatchers.eq(Topics.CREATED), org.mockito.ArgumentMatchers.eq(reference), anyString());
    }

    @Test
    void anOutageKeepsTheOrderOfTheEvents() throws Exception {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));
        String reference = file();
        decide(reference, "ACCEPTED", "ok");             // both events wait
        publisher.publishPending();
        assertEquals(2, outbox.countByPublishedAtIsNull());

        org.mockito.Mockito.reset(kafka);
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        publisher.publishPending();

        InOrder order = inOrder(kafka);
        order.verify(kafka).send(org.mockito.ArgumentMatchers.eq(Topics.CREATED), anyString(), anyString());
        order.verify(kafka).send(org.mockito.ArgumentMatchers.eq(Topics.DECIDED), anyString(), anyString());
        assertEquals(0, outbox.countByPublishedAtIsNull());
        assertTrue(outbox.findAll().stream().allMatch(e -> e.getPublishedAt() != null));
        assertFalse(outbox.findAll().isEmpty());
    }
}
