package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.LinkResult;
import org.aichazeroual.aiagent.credit.LinkStatus;
import org.aichazeroual.aiagent.credit.MyRequestResult;
import org.aichazeroual.aiagent.credit.MyRequestsResult;
import org.aichazeroual.aiagent.credit.RequestSummary;
import org.aichazeroual.aiagent.credit.SubmitResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Suivi Telegram": what the bot shows to a customer who asks for the state of its requests. */
class RequestTrackingTests {

    static final Instant FILED = Instant.parse("2026-12-21T20:05:32Z");
    static final Instant DECIDED = Instant.parse("2026-12-21T20:07:10Z");

    static String local(Instant instant) {
        return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(instant.atZone(ZoneId.of("GMT")));
    }

    /** credit-service as the bot sees it: it answers what the test prepared, and records the asked identity. */
    static class FakeCredit implements CreditGateway {
        MyRequestsResult list = new MyRequestsResult(true, null, 0, List.of());
        MyRequestResult one = new MyRequestResult(true, false, "Aucune demande de ce numéro dans votre compte.", null);
        boolean down;
        final List<String> asked = new ArrayList<>();

        @Override public LinkResult linkTelegramAccount(long id, String code) { throw new UnsupportedOperationException(); }
        @Override public LinkStatus telegramLinkStatus(long id) { throw new UnsupportedOperationException(); }
        @Override public SubmitResult submitCreditRequest(long id, BigDecimal a, int m, String c) { throw new UnsupportedOperationException(); }

        @Override public MyRequestsResult myCreditRequests(long id) {
            asked.add("list " + id);
            if (down) throw new CreditServiceUnavailableException("down", null);
            return list;
        }

        @Override public MyRequestResult myCreditRequest(long id, String reference) {
            asked.add("one " + id + " " + reference);
            if (down) throw new CreditServiceUnavailableException("down", null);
            return one;
        }
    }

    static RequestSummary pending(String ref, String amount, int months, String channel) {
        return new RequestSummary(ref, new BigDecimal(amount), months, "PENDING", channel, FILED, null, null);
    }

    static RequestSummary decided(String ref, String status, String reason) {
        return new RequestSummary(ref, new BigDecimal("8000"), 12, status, "TELEGRAM", FILED, DECIDED, reason);
    }

    FakeCredit credit = new FakeCredit();
    RequestTracking tracking;

    @BeforeEach
    void setUp() {
        tracking = new RequestTracking(credit, "GMT");
    }

    // ---- /mes_demandes ----

    @Test
    void listsTheRequestsWithTheirStatusDecisionAndChannel() {
        credit.list = new MyRequestsResult(true, null, 3, List.of(
                pending("CR-XST7Z2QZ", "20000", 48, "ANGULAR"),
                decided("CR-6YNBCW5P", "ACCEPTED", "Dossier complet et revenus suffisants"),
                decided("CR-REFUSED1", "REFUSED", "Taux d'endettement trop élevé")));

        String text = tracking.list(42);

        assertTrue(text.startsWith("Vos demandes de crédit (3) :"), text);
        assertTrue(text.contains("⏳ En attente — CR-XST7Z2QZ"), text);
        assertTrue(text.contains("20 000,00 MAD sur 48 mois, déposée le " + local(FILED) + " (application web)"), text);
        assertTrue(text.contains("✅ Acceptée — CR-6YNBCW5P"), text);
        assertTrue(text.contains("(Telegram)"), text);
        assertTrue(text.contains("Décision le " + local(DECIDED) + " : Dossier complet et revenus suffisants"), text);
        assertTrue(text.contains("❌ Refusée — CR-REFUSED1"), text);
        assertTrue(text.contains("Taux d'endettement trop élevé"), text);
        assertTrue(text.contains("/statut CR-XXXXXXXX"), text);
    }

    @Test
    void aPendingRequestShowsNoDecisionLine() {
        credit.list = new MyRequestsResult(true, null, 1, List.of(pending("CR-XST7Z2QZ", "20000", 48, "ANGULAR")));

        assertFalse(tracking.list(42).contains("Décision"));
    }

    @Test
    void theIdentityAskedIsTheTelegramIdOfTheSender() {
        tracking.list(42);
        tracking.detail(42, "CR-ABCD2345");

        assertEquals(List.of("list 42", "one 42 CR-ABCD2345"), credit.asked);
    }

    @Test
    void saysWhenThereIsNoRequestYet() {
        assertEquals(RequestTracking.NO_REQUEST, tracking.list(42));
    }

    @Test
    void whenTheAccountIsNotLinked_itIsExplained() {
        credit.list = new MyRequestsResult(false, "Ce compte Telegram n'est pas associé à un compte E-Bank. Associez-le d'abord avec /lier.", 0, List.of());

        assertTrue(tracking.list(42).contains("/lier"));
    }

    @Test
    void whenThereAreMoreThanTheListedOnes_itSaysSo() {
        List<RequestSummary> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add(pending("CR-00000" + i + "AB", "1000", 12, "ANGULAR"));
        credit.list = new MyRequestsResult(true, null, 12, ten);

        String text = tracking.list(42);

        assertTrue(text.contains("Vos demandes de crédit (12)"), text);
        assertTrue(text.contains("Les 10 plus récentes sur 12 sont affichées"), text);
    }

    @Test
    void whenCreditServiceIsDown_theCustomerIsTold() {
        credit.down = true;

        assertEquals(RequestTracking.UNAVAILABLE, tracking.list(42));
        assertEquals(RequestTracking.UNAVAILABLE, tracking.detail(42, "CR-ABCD2345"));
    }

    @Test
    void theDatesAreShownInTheConfiguredTimeZone() {
        credit.list = new MyRequestsResult(true, null, 1, List.of(pending("CR-XST7Z2QZ", "20000", 48, "ANGULAR")));

        assertTrue(new RequestTracking(credit, "GMT").list(42).contains("21/12/2026 20:05"));
        assertTrue(new RequestTracking(credit, "+01:00").list(42).contains("21/12/2026 21:05"));
    }

    // ---- /statut ----

    @Test
    void showsTheDetailOfOneRequest_withTheDecision() {
        credit.one = new MyRequestResult(true, true, null, decided("CR-6YNBCW5P", "ACCEPTED", "Dossier complet"));

        String text = tracking.detail(42, "CR-6YNBCW5P");

        assertTrue(text.startsWith("Demande CR-6YNBCW5P"), text);
        assertTrue(text.contains("Statut : ✅ Acceptée"), text);
        assertTrue(text.contains("Montant : 8 000,00 MAD sur 12 mois"), text);
        assertTrue(text.contains("Décision le " + local(DECIDED) + " : Dossier complet"), text);
    }

    @Test
    void aPendingRequestIsShownAsBeingExamined() {
        credit.one = new MyRequestResult(true, true, null, pending("CR-XST7Z2QZ", "20000", 48, "ANGULAR"));

        String text = tracking.detail(42, "CR-XST7Z2QZ");

        assertTrue(text.contains("Statut : ⏳ En attente"), text);
        assertTrue(text.contains("Un conseiller l'examine"), text);
        assertFalse(text.contains("Décision le"));
    }

    @Test
    void aReferenceThatIsNotTheCustomers_getsTheSameAnswerAsAnUnknownOne() {
        // credit-service answers "found: false" for both; the bot says the same thing for both
        credit.one = new MyRequestResult(true, false, "Aucune demande de ce numéro dans votre compte.", null);

        assertEquals(RequestTracking.NOT_FOUND, tracking.detail(42, "CR-OTHERONE"));
        assertEquals(RequestTracking.NOT_FOUND, tracking.detail(42, "CR-UNKNOWN2"));
    }

    @Test
    void statusWithoutReferenceExplainsHowToUseIt_withoutAskingCreditService() {
        assertEquals(RequestTracking.STATUS_USAGE, tracking.detail(42, ""));
        assertEquals(RequestTracking.STATUS_USAGE, tracking.detail(42, "   "));
        assertTrue(credit.asked.isEmpty());
    }

    @Test
    void statusOnAnUnlinkedAccountIsExplained() {
        credit.one = new MyRequestResult(false, false, "Ce compte Telegram n'est pas associé à un compte E-Bank. Associez-le d'abord avec /lier.", null);

        assertTrue(tracking.detail(42, "CR-ABCD2345").contains("/lier"));
    }
}
