package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.LinkResult;
import org.aichazeroual.aiagent.credit.LinkStatus;
import org.aichazeroual.aiagent.credit.SubmitResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Telegram filing of a credit request. The rule that matters: nothing is sent to credit-service before an
 * explicit "oui" to the summary, so an interrupted conversation never creates a request.
 */
class CreditConversationTests {

    static class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    /** A credit-service that records what it receives. */
    static class FakeCredit implements CreditGateway {
        final List<String> filed = new ArrayList<>();          // "userId amount months confirmationId"
        final List<String> confirmationIds = new ArrayList<>();
        final List<String> seenConfirmationIds = new ArrayList<>();   // every id received, repeated calls included
        final AtomicInteger calls = new AtomicInteger();
        boolean linked = true;
        boolean down;
        int failuresBeforeSuccess;
        SubmitResult refusal;
        Runnable duringSubmit = () -> { };

        @Override public LinkResult linkTelegramAccount(long id, String code) { throw new UnsupportedOperationException(); }
        @Override public org.aichazeroual.aiagent.credit.MyRequestsResult myCreditRequests(long id) { throw new UnsupportedOperationException(); }
        @Override public org.aichazeroual.aiagent.credit.MyRequestResult myCreditRequest(long id, String reference) { throw new UnsupportedOperationException(); }

        @Override public LinkStatus telegramLinkStatus(long id) {
            if (down) throw new CreditServiceUnavailableException("down", null);
            return new LinkStatus(linked, linked ? "client1" : null);
        }

        @Override public synchronized SubmitResult submitCreditRequest(long id, BigDecimal amount, int months, String confirmationId) {
            calls.incrementAndGet();
            seenConfirmationIds.add(confirmationId);
            duringSubmit.run();
            if (failuresBeforeSuccess > 0) {
                failuresBeforeSuccess--;
                throw new CreditServiceUnavailableException("answer lost", null);
            }
            if (refusal != null) return refusal;
            // idempotent, like credit-service: the same confirmation id gives the same request
            int index = confirmationIds.indexOf(confirmationId);
            if (index < 0) {
                confirmationIds.add(confirmationId);
                filed.add(id + " " + amount.toPlainString() + " " + months + " " + confirmationId);
                index = confirmationIds.size() - 1;
            }
            return new SubmitResult(true, "CR-TEST000" + (index + 1), "PENDING", "Votre demande est enregistrée.");
        }
    }

    MovingClock clock = new MovingClock();
    FakeCredit credit = new FakeCredit();
    CreditConversation conversation;
    static final long USER = 42;

    @BeforeEach
    void setUp() {
        conversation = new CreditConversation(credit, clock, 10);
    }

    /** Runs the conversation up to the summary. */
    String toSummary(long user, String amount, String duration) {
        conversation.start(user);
        conversation.answer(user, amount);
        return conversation.answer(user, duration);
    }

    // ---- the happy path ----

    @Test
    void theCustomerIsAskedForTheAmount_theDuration_thenASummary_andNothingIsFiledYet() {
        assertTrue(conversation.start(USER).contains("Quel montant"));
        assertTrue(conversation.isActive(USER));
        assertTrue(conversation.answer(USER, "15000").contains("Sur quelle durée"));
        String summary = conversation.answer(USER, "36");

        assertTrue(summary.contains("Récapitulatif"), summary);
        assertTrue(summary.contains("15 000,00 MAD"), summary);
        assertTrue(summary.contains("36 mois"), summary);
        assertTrue(summary.contains("« oui »"), summary);
        assertEquals(0, credit.calls.get(), "nothing is sent before the confirmation");
    }

    @Test
    void anExplicitOuiFilesTheRequest_andGivesTheReference() {
        toSummary(USER, "15000", "36");

        String answer = conversation.answer(USER, "oui");

        assertTrue(answer.startsWith("✅"), answer);
        assertTrue(answer.contains("CR-TEST0001"), answer);
        assertTrue(answer.contains("15 000,00 MAD sur 36 mois"), answer);
        assertTrue(answer.contains("En attente"), answer);
        assertEquals(1, credit.filed.size());
        assertTrue(credit.filed.get(0).startsWith("42 15000 36 "), credit.filed.get(0));
        assertFalse(conversation.isActive(USER), "the conversation is over");
    }

    @Test
    void theAnswerOuiIsAcceptedInSeveralForms() {
        for (String yes : new String[]{"oui", "Oui", "OUI !", "  oui. ", "confirmer", "Je confirme", "oui, je confirme"}) {
            setUp();
            credit = new FakeCredit();
            conversation = new CreditConversation(credit, clock, 10);
            toSummary(USER, "1000", "12");

            assertTrue(conversation.answer(USER, yes).startsWith("✅"), yes);
            assertEquals(1, credit.filed.size(), yes);
        }
    }

    // ---- nothing is filed without the explicit confirmation ----

    @Test
    void anInterruptedConversationFilesNothing() {
        // the customer answers the questions, sees the summary, and never answers
        toSummary(USER, "15000", "36");
        // ... and also stops after the first question
        conversation.start(7);
        conversation.answer(7, "5000");

        clock.advance(Duration.ofHours(2));

        assertEquals(0, credit.calls.get());
        assertEquals(0, credit.filed.size());
    }

    @Test
    void nonCancelsAtAnyStep_andNothingIsFiled() {
        toSummary(USER, "15000", "36");
        assertEquals(CreditConversation.CANCELLED, conversation.answer(USER, "non"));
        assertFalse(conversation.isActive(USER));

        conversation.start(USER);
        assertEquals(CreditConversation.CANCELLED, conversation.answer(USER, "annuler"));   // at the first question

        conversation.start(USER);
        conversation.answer(USER, "1000");
        assertEquals(CreditConversation.CANCELLED, conversation.answer(USER, "Non !"));     // at the second

        assertEquals(0, credit.calls.get());
    }

    @Test
    void theAnnulerCommandDropsTheConversation() {
        toSummary(USER, "15000", "36");

        assertEquals(CreditConversation.CANCELLED, conversation.cancel(USER));
        assertEquals(CreditConversation.NOTHING_TO_CANCEL, conversation.cancel(USER));
        assertEquals(0, credit.calls.get());
    }

    @Test
    void anythingButAnExplicitOuiFilesNothing_andAsksAgain() {
        toSummary(USER, "15000", "36");

        for (String notAYes : new String[]{"peut-être", "ok", "d'accord", "yes", "oui mais pas 36 mois", "ouiii", "👍", "36", "15000", ""}) {
            assertEquals(CreditConversation.ASK_CONFIRMATION_AGAIN, conversation.answer(USER, notAYes), notAYes);
        }
        assertEquals(0, credit.calls.get());
        assertTrue(conversation.isActive(USER), "the summary is still waiting for an answer");
        assertTrue(conversation.answer(USER, "oui").startsWith("✅"));   // and an explicit oui still works
    }

    @Test
    void aSummaryNotConfirmedInTimeCanNotBeConfirmedLater() {
        toSummary(USER, "15000", "36");
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));

        String answer = conversation.answer(USER, "oui");   // a forgotten "oui", much later

        assertEquals(CreditConversation.EXPIRED, answer);
        assertEquals(0, credit.calls.get());
        assertFalse(conversation.isActive(USER));
    }

    @Test
    void theTimeLimitCountsFromTheLastMessage() {
        conversation.start(USER);
        clock.advance(Duration.ofMinutes(9));
        conversation.answer(USER, "15000");
        clock.advance(Duration.ofMinutes(9));
        conversation.answer(USER, "36");
        clock.advance(Duration.ofMinutes(9));   // 27 minutes in total, but never 10 without a message

        assertTrue(conversation.answer(USER, "oui").startsWith("✅"));
    }

    @Test
    void restartingWithCreditReplacesTheUnfinishedConversation() {
        toSummary(USER, "15000", "36");

        conversation.start(USER);   // /credit again
        conversation.answer(USER, "2000");
        conversation.answer(USER, "6");
        conversation.answer(USER, "oui");

        assertEquals(1, credit.filed.size());
        assertTrue(credit.filed.get(0).startsWith("42 2000 6 "), "the new summary was confirmed, not the old one");
    }

    // ---- who may file ----

    @Test
    void anUnlinkedAccountIsToldToLinkFirst_andNothingIsCollected() {
        credit.linked = false;

        assertEquals(CreditConversation.NOT_LINKED, conversation.start(USER));
        assertFalse(conversation.isActive(USER));
    }

    @Test
    void whenCreditServiceIsDownAtTheStart_theCustomerIsTold() {
        credit.down = true;

        assertEquals(CreditConversation.UNAVAILABLE_START, conversation.start(USER));
        assertFalse(conversation.isActive(USER));
    }

    @Test
    void theConversationsOfTwoTelegramUsersAreIndependent() {
        conversation.start(1);
        conversation.start(2);
        conversation.answer(1, "1000");
        conversation.answer(2, "2000");
        conversation.answer(1, "12");
        conversation.answer(2, "24");
        conversation.answer(2, "oui");   // only user 2 confirms

        assertEquals(1, credit.filed.size());
        assertTrue(credit.filed.get(0).startsWith("2 2000 24 "));
        assertTrue(conversation.isActive(1), "user 1 is still waiting at its own summary");
    }

    // ---- the answers of the customer ----

    @Test
    void theAmountIsUnderstoodInSeveralWrittenForms() {
        for (String[] pair : new String[][]{{"15000", "15 000,00"}, {"15 000", "15 000,00"}, {"15000,50", "15 000,50"},
                {"15000.5", "15 000,50"}, {"15.000", "15 000,00"}, {"15.000,50", "15 000,50"}, {"15 000 MAD", "15 000,00"},
                {"15000 dh", "15 000,00"}, {"  1 ", "1,00"}}) {
            String summary = toSummary(USER, pair[0], "12");
            assertTrue(summary.contains("Montant : " + pair[1] + " MAD"), pair[0] + " -> " + summary);
            conversation.cancel(USER);
        }
    }

    @Test
    void anAmountThatIsNotUnderstoodIsAskedAgain_withoutLeavingTheStep() {
        conversation.start(USER);

        for (String bad : new String[]{"beaucoup", "abc", "12,345", "15000 euros", "1e6", "-5x", "1.2.3", "15000000000000"}) {
            assertEquals(CreditConversation.BAD_AMOUNT, conversation.answer(USER, bad), bad);
        }
        assertTrue(conversation.answer(USER, "1000").contains("Sur quelle durée"), "still waiting for the amount");
    }

    @Test
    void anAmountOutOfTheLimitsIsRefused() {
        conversation.start(USER);

        assertEquals(CreditConversation.AMOUNT_RANGE, conversation.answer(USER, "0"));
        assertEquals(CreditConversation.AMOUNT_RANGE, conversation.answer(USER, "0,50"));
        assertEquals(CreditConversation.AMOUNT_RANGE, conversation.answer(USER, "10000001"));
        assertTrue(conversation.answer(USER, "10000000").contains("Sur quelle durée"));
    }

    @Test
    void theDurationIsUnderstoodInMonthsOrYears() {
        for (String[] pair : new String[][]{{"36", "36"}, {"36 mois", "36"}, {"3 ans", "36"}, {"1 an", "12"}, {"30 ANS", "360"}, {"1", "1"}}) {
            String summary = toSummary(USER, "1000", pair[0]);
            assertTrue(summary.contains("Durée : " + pair[1] + " mois"), pair[0] + " -> " + summary);
            conversation.cancel(USER);
        }
    }

    @Test
    void aBadDurationIsAskedAgain_andOutOfLimitsIsRefused() {
        conversation.start(USER);
        conversation.answer(USER, "1000");

        assertEquals(CreditConversation.BAD_DURATION, conversation.answer(USER, "longtemps"));
        assertEquals(CreditConversation.BAD_DURATION, conversation.answer(USER, "2,5 ans"));
        assertEquals(CreditConversation.DURATION_RANGE, conversation.answer(USER, "0"));
        assertEquals(CreditConversation.DURATION_RANGE, conversation.answer(USER, "361"));
        assertEquals(CreditConversation.DURATION_RANGE, conversation.answer(USER, "31 ans"));
        assertTrue(conversation.answer(USER, "360").contains("Récapitulatif"));
        assertEquals(0, credit.calls.get());
    }

    // ---- no duplicate ----

    @Test
    void twoOuiAtTheSameMoment_fileOneRequest() throws Exception {
        toSummary(USER, "15000", "36");
        CountDownLatch inside = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        credit.duringSubmit = () -> {
            inside.countDown();
            try { release.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);

        var first = pool.submit(() -> conversation.answer(USER, "oui"));
        assertTrue(inside.await(10, TimeUnit.SECONDS));            // the first oui is being processed
        String second = conversation.answer(USER, "oui");          // the second one arrives meanwhile
        release.countDown();
        String firstAnswer = first.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(CreditConversation.SUBMITTING, second);
        assertTrue(firstAnswer.startsWith("✅"));
        assertEquals(1, credit.filed.size());
        assertEquals(1, credit.calls.get(), "credit-service was called once");
    }

    @Test
    void aOuiAfterTheRequestWasFiledDoesNotFileAnother() {
        toSummary(USER, "15000", "36");
        conversation.answer(USER, "oui");

        assertFalse(conversation.isActive(USER));
        assertEquals(1, credit.filed.size());
        // a "oui" now is an ordinary message (TelegramCommands gives it to the assistant): no conversation, no filing
        assertEquals(CreditConversation.NOTHING_TO_CANCEL, conversation.answer(USER, "oui"));
        assertEquals(1, credit.calls.get());
    }

    // ---- failures ----

    @Test
    void whenCreditServiceFails_theCustomerKeepsItsSummaryAndCanRetry_withTheSameConfirmation() {
        toSummary(USER, "15000", "36");
        credit.failuresBeforeSuccess = 1;

        String failed = conversation.answer(USER, "oui");
        assertEquals(CreditConversation.SUBMIT_UNAVAILABLE, failed);
        assertTrue(conversation.isActive(USER), "the summary is still there");
        assertEquals(0, credit.filed.size());

        String retried = conversation.answer(USER, "oui");   // same summary, same confirmation id
        assertTrue(retried.startsWith("✅"), retried);
        assertEquals(1, credit.filed.size());
        assertEquals(2, credit.calls.get());
    }

    @Test
    void theRetryAfterALostAnswerSendsTheSameConfirmationId_soCreditServiceCanNotFileTwice() {
        toSummary(USER, "15000", "36");
        credit.failuresBeforeSuccess = 1;   // the first call may have been registered, its answer is lost

        conversation.answer(USER, "oui");                  // fails
        String retried = conversation.answer(USER, "oui"); // retry of the same summary

        assertTrue(retried.startsWith("✅"));
        assertEquals(2, credit.seenConfirmationIds.size());
        assertEquals(credit.seenConfirmationIds.get(0), credit.seenConfirmationIds.get(1),
                "the same id: credit-service answers with the request already registered");
        assertEquals(1, credit.filed.size());
    }

    @Test
    void aRefusalOfCreditServiceIsShown_andTheConversationEnds() {
        toSummary(USER, "15000", "36");
        credit.refusal = new SubmitResult(false, null, null, "Ce compte Telegram n'est pas associé à un compte E-Bank.");

        String answer = conversation.answer(USER, "oui");

        assertTrue(answer.startsWith("❌"));
        assertTrue(answer.contains("n'est pas associé"));
        assertFalse(conversation.isActive(USER));
    }

    @Test
    void eachSummaryHasItsOwnConfirmationId() {
        toSummary(USER, "15000", "36");
        conversation.answer(USER, "oui");
        toSummary(USER, "15000", "36");   // the customer files a second, identical request on purpose
        conversation.answer(USER, "oui");

        assertEquals(2, credit.filed.size());
        assertNotEquals(credit.confirmationIds.get(0), credit.confirmationIds.get(1));
    }
}
