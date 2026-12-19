package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.outbox.OutboxEventRepository;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.aichazeroual.creditservice.service.CreditRequestService;
import org.aichazeroual.creditservice.service.Requester;
import org.aichazeroual.creditservice.telegram.MyRequestResult;
import org.aichazeroual.creditservice.telegram.MyRequestsResult;
import org.aichazeroual.creditservice.telegram.RequestSummary;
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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Suivi Telegram": a customer follows its own requests from the bot, and only its own. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:telegram-tracking-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@ActiveProfiles("test")
class TelegramTrackingToolTests {

    static final long TELEGRAM_CLIENT1 = 111L;
    static final long TELEGRAM_CLIENT2 = 222L;
    static final long TELEGRAM_UNLINKED = 999L;
    static final Requester CLIENT1 = new Requester("sub-client1", "client1");
    static final Requester CLIENT2 = new Requester("sub-client2", "client2");
    static final Requester ADVISOR = new Requester("sub-advisor1", "advisor1");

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
        links.link(TELEGRAM_CLIENT1, links.generateCode(CLIENT1).getCode());
        links.link(TELEGRAM_CLIENT2, links.generateCode(CLIENT2).getCode());
    }

    String file(Requester who, String amount, int months, Channel channel) {
        return service.submit(who, new BigDecimal(amount), months, channel).getReference();
    }

    // ---- the list ----

    @Test
    void aCustomerSeesItsOwnRequests_fromBothChannels_mostRecentFirst() throws Exception {
        String first = file(CLIENT1, "20000", 48, Channel.ANGULAR);
        Thread.sleep(5);
        String second = file(CLIENT1, "8000", 12, Channel.TELEGRAM);

        MyRequestsResult result = tools.getMyCreditRequests(TELEGRAM_CLIENT1);

        assertTrue(result.linked());
        assertEquals(2, result.total());
        assertEquals(List.of(second, first), result.requests().stream().map(RequestSummary::reference).toList());
        assertEquals(Channel.TELEGRAM, result.requests().get(0).channel());
        assertEquals(Channel.ANGULAR, result.requests().get(1).channel());
        assertEquals(CreditStatus.PENDING, result.requests().get(0).status());
    }

    @Test
    void aCustomerNeverSeesTheRequestsOfAnotherCustomer() throws Exception {
        String mine = file(CLIENT1, "20000", 48, Channel.ANGULAR);
        String hers = file(CLIENT2, "5000", 12, Channel.ANGULAR);

        MyRequestsResult forClient1 = tools.getMyCreditRequests(TELEGRAM_CLIENT1);
        MyRequestsResult forClient2 = tools.getMyCreditRequests(TELEGRAM_CLIENT2);

        assertEquals(List.of(mine), forClient1.requests().stream().map(RequestSummary::reference).toList());
        assertEquals(List.of(hers), forClient2.requests().stream().map(RequestSummary::reference).toList());
        // and what leaves the tool (the JSON that MCP sends) holds nothing about anybody else, nor about ownership
        String sent = json.writeValueAsString(forClient1);
        assertFalse(sent.contains(hers), sent);
        assertFalse(sent.contains("client2") || sent.contains("sub-client"), sent);
    }

    @Test
    void theDecisionAndItsReasonAreShownOnceTheAdvisorHasDecided() {
        String reference = file(CLIENT1, "8000", 12, Channel.TELEGRAM);
        service.decide(reference, CreditStatus.ACCEPTED, "Dossier complet", ADVISOR);

        RequestSummary summary = tools.getMyCreditRequests(TELEGRAM_CLIENT1).requests().get(0);

        assertEquals(CreditStatus.ACCEPTED, summary.status());
        assertEquals("Dossier complet", summary.decisionReason());
        assertNotNull(summary.decidedAt());
    }

    @Test
    void aPendingRequestHasNoDecisionYet() {
        file(CLIENT1, "8000", 12, Channel.TELEGRAM);

        RequestSummary summary = tools.getMyCreditRequests(TELEGRAM_CLIENT1).requests().get(0);

        assertNull(summary.decidedAt());
        assertNull(summary.decisionReason());
    }

    @Test
    void aCustomerWithoutRequest_getsAnEmptyList() {
        MyRequestsResult result = tools.getMyCreditRequests(TELEGRAM_CLIENT1);

        assertTrue(result.linked());
        assertEquals(0, result.total());
        assertTrue(result.requests().isEmpty());
    }

    @Test
    void onlyTheTenMostRecentAreListed_withTheTotal() {
        for (int i = 0; i < 12; i++) {
            file(CLIENT1, "1000", 12, Channel.ANGULAR);
        }

        MyRequestsResult result = tools.getMyCreditRequests(TELEGRAM_CLIENT1);

        assertEquals(12, result.total());
        assertEquals(10, result.requests().size());
    }

    @Test
    void anUnlinkedTelegramAccountGetsNothing() {
        file(CLIENT1, "1000", 12, Channel.ANGULAR);

        MyRequestsResult result = tools.getMyCreditRequests(TELEGRAM_UNLINKED);

        assertFalse(result.linked());
        assertTrue(result.requests().isEmpty());
        assertTrue(result.message().contains("/lier"));
    }

    @Test
    void afterUnlinking_theBotNoLongerShowsTheRequests() {
        file(CLIENT1, "1000", 12, Channel.ANGULAR);
        links.unlink(CLIENT1);

        assertFalse(tools.getMyCreditRequests(TELEGRAM_CLIENT1).linked());
    }

    // ---- one request ----

    @Test
    void aCustomerSeesOneOfItsRequestsByReference_whateverTheCase() {
        String reference = file(CLIENT1, "8000", 12, Channel.TELEGRAM);

        MyRequestResult exact = tools.getMyCreditRequest(TELEGRAM_CLIENT1, reference);
        MyRequestResult lower = tools.getMyCreditRequest(TELEGRAM_CLIENT1, "  " + reference.toLowerCase() + " ");

        assertTrue(exact.found());
        assertEquals(reference, exact.request().reference());
        assertTrue(lower.found());
    }

    @Test
    void theRequestOfAnotherCustomerIsAnsweredLikeAnUnknownReference() {
        String hers = file(CLIENT2, "5000", 12, Channel.ANGULAR);

        MyRequestResult stolen = tools.getMyCreditRequest(TELEGRAM_CLIENT1, hers);       // exists, but not client1's
        MyRequestResult unknown = tools.getMyCreditRequest(TELEGRAM_CLIENT1, "CR-ZZZZZZZZ");   // does not exist

        assertFalse(stolen.found());
        assertNull(stolen.request());
        // the same answer: the bot can not be used to find out which references exist
        assertEquals(unknown, stolen);
        assertEquals("Aucune demande de ce numéro dans votre compte.", stolen.message());
    }

    @Test
    void aMalformedReferenceIsNotFound() {
        file(CLIENT1, "1000", 12, Channel.ANGULAR);

        for (String bad : new String[]{"", "  ", null, "CR-", "123", "CR-12345", "CR-1234567890", "'; DROP TABLE", "../../etc"}) {
            MyRequestResult result = tools.getMyCreditRequest(TELEGRAM_CLIENT1, bad);
            assertFalse(result.found(), String.valueOf(bad));
            assertTrue(result.linked());
        }
    }

    @Test
    void oneRequestRequiresALinkedAccount() {
        String reference = file(CLIENT1, "1000", 12, Channel.ANGULAR);

        MyRequestResult result = tools.getMyCreditRequest(TELEGRAM_UNLINKED, reference);

        assertFalse(result.linked());
        assertFalse(result.found());
        assertNull(result.request());
    }

    @Test
    void theToolsDoNotChangeAnything() {
        String reference = file(CLIENT1, "8000", 12, Channel.TELEGRAM);
        long requestsBefore = requests.count();
        long eventsBefore = outbox.count();

        tools.getMyCreditRequests(TELEGRAM_CLIENT1);
        tools.getMyCreditRequest(TELEGRAM_CLIENT1, reference);

        assertEquals(requestsBefore, requests.count());
        assertEquals(eventsBefore, outbox.count());
    }
}
