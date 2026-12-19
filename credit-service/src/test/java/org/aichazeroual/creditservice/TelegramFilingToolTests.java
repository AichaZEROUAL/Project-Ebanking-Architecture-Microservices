package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.outbox.OutboxEvent;
import org.aichazeroual.creditservice.outbox.OutboxEventRepository;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.aichazeroual.creditservice.service.CreditRequestService;
import org.aichazeroual.creditservice.service.Requester;
import org.aichazeroual.creditservice.telegram.LinkStatusResult;
import org.aichazeroual.creditservice.telegram.SubmitResult;
import org.aichazeroual.creditservice.telegram.TelegramLinkCodeRepository;
import org.aichazeroual.creditservice.telegram.TelegramLinkRepository;
import org.aichazeroual.creditservice.telegram.TelegramLinkService;
import org.aichazeroual.creditservice.telegram.TelegramTools;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The MCP tool that files a credit request for a Telegram user: identity, rules, and no duplicate. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:telegram-filing-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@ActiveProfiles("test")
class TelegramFilingToolTests {

    static final long TELEGRAM_CLIENT1 = 111L;
    static final long TELEGRAM_CLIENT2 = 222L;
    static final long TELEGRAM_UNLINKED = 999L;

    @Autowired TelegramTools tools;
    @Autowired TelegramLinkService links;
    @Autowired TelegramLinkCodeRepository codes;
    @Autowired TelegramLinkRepository linkRepository;
    @Autowired CreditRequestRepository requests;
    @Autowired CreditRequestService service;
    @Autowired OutboxEventRepository outbox;
    @Autowired JsonMapper json;

    @BeforeEach
    void setUp() {
        outbox.deleteAll();
        requests.deleteAll();
        linkRepository.deleteAll();
        codes.deleteAll();
        links.link(TELEGRAM_CLIENT1, links.generateCode(new Requester("sub-client1", "client1")).getCode());
        links.link(TELEGRAM_CLIENT2, links.generateCode(new Requester("sub-client2", "client2")).getCode());
    }

    static String confirmation() {
        return UUID.randomUUID().toString();
    }

    SubmitResult file(long telegramUser, String amount, int months, String confirmation) {
        return tools.submitCreditRequest(telegramUser, new BigDecimal(amount), months, confirmation);
    }

    @Test
    void aLinkedCustomerFilesARequest_registeredAsPendingFromTelegram() {
        SubmitResult result = file(TELEGRAM_CLIENT1, "15000", 36, confirmation());

        assertTrue(result.submitted());
        assertTrue(result.reference().matches("CR-[A-Z2-9]{8}"), result.reference());
        assertEquals("PENDING", result.status());
        CreditRequest saved = requests.findByReference(result.reference()).orElseThrow();
        assertEquals(Channel.TELEGRAM, saved.getChannel());
        assertEquals(CreditStatus.PENDING, saved.getStatus());
        assertEquals(0, new BigDecimal("15000").compareTo(saved.getAmount()));
        assertEquals(36, saved.getDurationMonths());
    }

    @Test
    void theRequestBelongsToTheCustomerLinkedToThatTelegramAccount_andShowsInItsSpace() {
        SubmitResult mine = file(TELEGRAM_CLIENT1, "15000", 36, confirmation());
        SubmitResult hers = file(TELEGRAM_CLIENT2, "8000", 12, confirmation());

        CreditRequest first = requests.findByReference(mine.reference()).orElseThrow();
        assertEquals("sub-client1", first.getRequesterId());
        assertEquals("client1", first.getRequesterUsername());
        assertEquals("sub-client2", requests.findByReference(hers.reference()).orElseThrow().getRequesterId());
        // what the customer sees in Angular ("Mes demandes") comes from the same list
        List<CreditRequest> inClient1Space = service.findOwnedBy(new Requester("sub-client1", "client1"));
        assertEquals(List.of(mine.reference()), inClient1Space.stream().map(CreditRequest::getReference).toList());
    }

    @Test
    void theSameKafkaEventAsAnAngularFilingIsRecorded_withTheTelegramChannel() throws Exception {
        SubmitResult result = file(TELEGRAM_CLIENT1, "15000", 36, confirmation());

        List<OutboxEvent> events = outbox.findAll();
        assertEquals(1, events.size());
        OutboxEvent event = events.get(0);
        assertEquals("credit.request.created", event.getTopic());
        assertEquals(result.reference(), event.getMessageKey());
        assertEquals("TELEGRAM", json.readTree(event.getPayload()).get("channel").asString());
        assertEquals("client1", json.readTree(event.getPayload()).get("requesterUsername").asString());
    }

    @Test
    void anUnlinkedTelegramAccountCannotFile_andNothingIsCreated() {
        SubmitResult result = file(TELEGRAM_UNLINKED, "15000", 36, confirmation());

        assertFalse(result.submitted());
        assertNull(result.reference());
        assertTrue(result.message().contains("/lier"));
        assertEquals(0, requests.count());
        assertEquals(0, outbox.count());
    }

    @Test
    void aDissociatedAccountCannotFileAnymore() {
        links.unlink(new Requester("sub-client1", "client1"));

        assertFalse(file(TELEGRAM_CLIENT1, "15000", 36, confirmation()).submitted());
        assertEquals(0, requests.count());
    }

    @Test
    void theLimitsAreTheSameAsInTheWebApplication() {
        for (String amount : new String[]{"0", "0.99", "-5", "10000000.01", "99999999"}) {
            SubmitResult result = file(TELEGRAM_CLIENT1, amount, 12, confirmation());
            assertFalse(result.submitted(), amount);
            assertTrue(result.message().contains("montant"), amount + " -> " + result.message());
        }
        for (int months : new int[]{0, -1, 361, 1000}) {
            SubmitResult result = file(TELEGRAM_CLIENT1, "1000", months, confirmation());
            assertFalse(result.submitted(), String.valueOf(months));
            assertTrue(result.message().contains("durée"), months + " -> " + result.message());
        }
        assertEquals(0, requests.count());
        // the limits themselves are accepted
        assertTrue(file(TELEGRAM_CLIENT1, "1", 1, confirmation()).submitted());
        assertTrue(file(TELEGRAM_CLIENT1, "10000000", 360, confirmation()).submitted());
    }

    @Test
    void missingValuesAreRefused() {
        assertFalse(tools.submitCreditRequest(TELEGRAM_CLIENT1, null, 12, confirmation()).submitted());
        assertFalse(tools.submitCreditRequest(TELEGRAM_CLIENT1, new BigDecimal("1000"), null, confirmation()).submitted());
        assertEquals(0, requests.count());
    }

    @Test
    void aMissingOrAbsurdConfirmationIdIsRefused() {
        for (String bad : new String[]{null, "", "   ", "x".repeat(101)}) {
            assertFalse(file(TELEGRAM_CLIENT1, "1000", 12, bad).submitted(), String.valueOf(bad));
        }
        assertEquals(0, requests.count());
    }

    @Test
    void theSameConfirmationFilesOnlyOneRequest_evenIfTheCallIsRepeated() {
        String confirmation = confirmation();

        SubmitResult first = file(TELEGRAM_CLIENT1, "15000", 36, confirmation);
        SubmitResult repeated = file(TELEGRAM_CLIENT1, "15000", 36, confirmation);   // the bot retried after a lost answer

        assertTrue(first.submitted() && repeated.submitted());
        assertEquals(first.reference(), repeated.reference());
        assertEquals(1, requests.count());
        assertEquals(1, outbox.count());   // and a single "created" event
    }

    @Test
    void differentConfirmationsFileDifferentRequests() {
        SubmitResult a = file(TELEGRAM_CLIENT1, "15000", 36, confirmation());
        SubmitResult b = file(TELEGRAM_CLIENT1, "15000", 36, confirmation());   // the customer confirmed a second request

        assertNotEquals(a.reference(), b.reference());
        assertEquals(2, requests.count());
    }

    @Test
    void manyCallsAtTheSameMoment_withTheSameConfirmation_fileOneRequest() throws Exception {
        String confirmation = confirmation();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<SubmitResult>> futures = new java.util.ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<SubmitResult> call = () -> {
                start.await();
                return file(TELEGRAM_CLIENT1, "15000", 36, confirmation);
            };
            futures.add(pool.submit(call));
        }
        start.countDown();
        Set<String> references = new HashSet<>();
        for (Future<SubmitResult> f : futures) {
            SubmitResult result = f.get(30, TimeUnit.SECONDS);
            assertTrue(result.submitted());
            references.add(result.reference());
        }
        pool.shutdown();

        assertEquals(1, references.size(), "every call answers with the same request");
        assertEquals(1, requests.count());
        assertEquals(1, outbox.count());
    }

    @Test
    void aConfirmationIdOfAnotherCustomerIsNotReused() {
        String confirmation = confirmation();
        file(TELEGRAM_CLIENT1, "15000", 36, confirmation);

        assertThrows(IllegalArgumentException.class, () -> file(TELEGRAM_CLIENT2, "15000", 36, confirmation));
        assertEquals(1, requests.count());
    }

    @Test
    void theLinkStatusToolTellsWhoIsLinked() {
        LinkStatusResult linked = tools.telegramLinkStatus(TELEGRAM_CLIENT1);
        LinkStatusResult unlinked = tools.telegramLinkStatus(TELEGRAM_UNLINKED);

        assertTrue(linked.linked());
        assertEquals("client1", linked.username());
        assertFalse(unlinked.linked());
        assertNull(unlinked.username());
    }
}
