package org.aichazeroual.aiagent.credit;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The MCP client of the bot: arguments, reading of the answer, reconnection once, then "unavailable". */
class CreditMcpClientTests {

    JsonMapper json = JsonMapper.builder().build();

    /** A connection that records the calls and answers (or fails) as the test decides. */
    static class FakeConnection implements ToolCaller {
        final List<String> calls = new ArrayList<>();
        final List<Map<String, Object>> arguments = new ArrayList<>();
        final List<Object> answers;   // a String answer or an Exception to throw
        boolean closed;

        FakeConnection(Object... answers) {
            this.answers = new ArrayList<>(List.of(answers));
        }

        @Override
        public String call(String tool, Map<String, Object> args) throws Exception {
            calls.add(tool);
            arguments.add(args);
            Object next = answers.size() > 1 ? answers.remove(0) : answers.get(0);
            if (next instanceof Exception e) {
                throw e;
            }
            return (String) next;
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    static Supplier<ToolCaller> connections(FakeConnection... list) {
        var iterator = List.of(list).iterator();
        return () -> iterator.next();
    }

    @Test
    void callsTheLinkToolWithTheTelegramIdAndTheCode_andReadsTheAnswer() {
        var connection = new FakeConnection("{\"linked\":true,\"message\":\"ok\",\"username\":\"client1\"}");
        var client = new CreditMcpClient(connections(connection), json);

        LinkResult result = client.linkTelegramAccount(123456789L, "654321");

        assertTrue(result.linked());
        assertEquals("client1", result.username());
        assertEquals(List.of("linkTelegramAccount"), connection.calls);
        assertEquals(Map.of("telegramUserId", 123456789L, "code", "654321"), connection.arguments.get(0));
    }

    @Test
    void readsARefusal() {
        var client = new CreditMcpClient(connections(new FakeConnection("{\"linked\":false,\"message\":\"Code invalide ou expiré.\",\"username\":null}")), json);

        LinkResult result = client.linkTelegramAccount(1, "000000");

        assertFalse(result.linked());
        assertEquals("Code invalide ou expiré.", result.message());
    }

    @Test
    void theConnectionIsKeptForTheNextCalls() {
        var connection = new FakeConnection("{\"linked\":true,\"message\":\"ok\",\"username\":\"c\"}");
        var opened = new int[1];
        var client = new CreditMcpClient(() -> {
            opened[0]++;
            return connection;
        }, json);

        client.linkTelegramAccount(1, "111111");
        client.linkTelegramAccount(2, "222222");

        assertEquals(1, opened[0]);
        assertEquals(2, connection.calls.size());
    }

    @Test
    void aBrokenConnectionIsReplacedOnce_andTheCallSucceeds() {
        var broken = new FakeConnection(new java.io.IOException("session lost"));
        var fresh = new FakeConnection("{\"linked\":true,\"message\":\"ok\",\"username\":\"client1\"}");
        var client = new CreditMcpClient(connections(broken, fresh), json);

        LinkResult result = client.linkTelegramAccount(1, "123456");

        assertTrue(result.linked());
        assertTrue(broken.closed, "the broken connection is closed");
        assertEquals(1, fresh.calls.size());
    }

    @Test
    void whenCreditServiceStaysDown_theCallEndsWithUnavailable() {
        var first = new FakeConnection(new java.io.IOException("refused"));
        var second = new FakeConnection(new java.io.IOException("refused"));
        var client = new CreditMcpClient(connections(first, second), json);

        assertThrows(CreditServiceUnavailableException.class, () -> client.linkTelegramAccount(1, "123456"));
        assertTrue(first.closed && second.closed);
    }

    @Test
    void whenTheServiceCannotBeContactedAtAll_itIsUnavailable() {
        var client = new CreditMcpClient(() -> {
            throw new IllegalStateException("connection refused");
        }, json);

        assertThrows(CreditServiceUnavailableException.class, () -> client.linkTelegramAccount(1, "123456"));
    }

    @Test
    void anUnreadableAnswerIsAFailure_notACrash() {
        var client = new CreditMcpClient(connections(new FakeConnection("this is not json")), json);

        assertThrows(CreditServiceUnavailableException.class, () -> client.linkTelegramAccount(1, "123456"));
    }

    // ---- the other tools ----

    @Test
    void asksTheLinkStatusWithTheTelegramId() {
        var connection = new FakeConnection("{\"linked\":true,\"username\":\"client1\"}");
        var client = new CreditMcpClient(connections(connection), json);

        LinkStatus status = client.telegramLinkStatus(77L);

        assertTrue(status.linked());
        assertEquals("client1", status.username());
        assertEquals(List.of("telegramLinkStatus"), connection.calls);
        assertEquals(Map.of("telegramUserId", 77L), connection.arguments.get(0));
    }

    @Test
    void filesTheRequestWithTheConfirmationId_andReadsTheReference() {
        var connection = new FakeConnection("{\"submitted\":true,\"reference\":\"CR-ABCD2345\",\"status\":\"PENDING\",\"message\":\"ok\"}");
        var client = new CreditMcpClient(connections(connection), json);

        SubmitResult result = client.submitCreditRequest(77L, new java.math.BigDecimal("15000.50"), 36, "confirmation-1");

        assertTrue(result.submitted());
        assertEquals("CR-ABCD2345", result.reference());
        assertEquals("submitCreditRequest", connection.calls.get(0));
        assertEquals(Map.of("telegramUserId", 77L, "amount", new java.math.BigDecimal("15000.50"),
                "durationMonths", 36, "confirmationId", "confirmation-1"), connection.arguments.get(0));
    }

    @Test
    void aRetryAfterAFailureSendsTheSameConfirmationId() {
        var broken = new FakeConnection(new java.io.IOException("answer lost"));
        var fresh = new FakeConnection("{\"submitted\":true,\"reference\":\"CR-ABCD2345\",\"status\":\"PENDING\",\"message\":\"ok\"}");
        var client = new CreditMcpClient(connections(broken, fresh), json);

        client.submitCreditRequest(77L, new java.math.BigDecimal("1000"), 12, "confirmation-1");

        // both attempts carry the same id, so credit-service can not file two requests
        assertEquals("confirmation-1", broken.arguments.get(0).get("confirmationId"));
        assertEquals("confirmation-1", fresh.arguments.get(0).get("confirmationId"));
    }

    // ---- tracking ----

    @Test
    void asksTheListOfTheRequestsWithTheTelegramId_andReadsTheDates() {
        var connection = new FakeConnection("""
                {"linked":true,"message":null,"total":1,"requests":[{"reference":"CR-ABCD2345","amount":8000.00,"durationMonths":12,
                 "status":"ACCEPTED","channel":"TELEGRAM","submittedAt":"2026-12-21T21:05:32.661627700Z",
                 "decidedAt":"2026-12-21T21:07:10Z","decisionReason":"Dossier complet"}]}""");
        var client = new CreditMcpClient(connections(connection), json);

        MyRequestsResult result = client.myCreditRequests(77L);

        assertTrue(result.linked());
        assertEquals(1, result.total());
        RequestSummary r = result.requests().get(0);
        assertEquals("CR-ABCD2345", r.reference());
        assertEquals("ACCEPTED", r.status());
        assertEquals("Dossier complet", r.decisionReason());
        assertEquals(java.time.Instant.parse("2026-12-21T21:07:10Z"), r.decidedAt());
        assertEquals(List.of("getMyCreditRequests"), connection.calls);
        assertEquals(Map.of("telegramUserId", 77L), connection.arguments.get(0));
    }

    @Test
    void asksOneRequestByReference() {
        var connection = new FakeConnection("{\"linked\":true,\"found\":false,\"message\":\"Aucune demande de ce numéro dans votre compte.\",\"request\":null}");
        var client = new CreditMcpClient(connections(connection), json);

        MyRequestResult result = client.myCreditRequest(77L, "CR-ABCD2345");

        assertFalse(result.found());
        assertEquals("getMyCreditRequest", connection.calls.get(0));
        assertEquals(Map.of("telegramUserId", 77L, "reference", "CR-ABCD2345"), connection.arguments.get(0));
    }
}
