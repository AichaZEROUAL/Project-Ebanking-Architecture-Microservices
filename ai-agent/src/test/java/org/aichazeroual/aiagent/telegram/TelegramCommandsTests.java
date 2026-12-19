package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.LinkResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The commands of the bot: handled by code, with the Telegram identity of the sender, never by the language model. */
class TelegramCommandsTests {

    CreditGateway credit = mock(CreditGateway.class);
    CreditConversation conversation = mock(CreditConversation.class);
    RequestTracking tracking = mock(RequestTracking.class);
    TelegramCommands commands;

    @BeforeEach
    void setUp() {
        commands = new TelegramCommands(credit, conversation, tracking);
    }

    @Test
    void anOrdinaryMessageIsNotACommand_itGoesToTheAssistant() {
        assertEquals(Optional.empty(), commands.handle(1, "Quels sont les clients ?"));
        assertEquals(Optional.empty(), commands.handle(1, "  bonjour /lier 123456"));
        verifyNoInteractions(credit);
    }

    @Test
    void startAndHelpExplainHowToLink() {
        assertTrue(commands.handle(1, "/start").orElseThrow().contains("/lier"));
        assertTrue(commands.handle(1, "/aide").orElseThrow().contains("/lier CODE"));
        verifyNoInteractions(credit);
    }

    @Test
    void linkSendsTheCodeAndTheTelegramIdentityOfTheSender() {
        when(credit.linkTelegramAccount(42, "123456"))
                .thenReturn(new LinkResult(true, "Votre compte Telegram est maintenant associé à votre compte E-Bank (client1).", "client1"));

        String answer = commands.handle(42, "/lier 123456").orElseThrow();

        assertTrue(answer.startsWith("✅"));
        assertTrue(answer.contains("client1"));
        verify(credit).linkTelegramAccount(42, "123456");   // the id comes from Telegram, not from the text
    }

    @Test
    void aRefusedCodeIsReportedToTheUser() {
        when(credit.linkTelegramAccount(42, "000000"))
                .thenReturn(new LinkResult(false, "Code invalide ou expiré. Générez un nouveau code dans l'application web.", null));

        String answer = commands.handle(42, "/lier 000000").orElseThrow();

        assertTrue(answer.startsWith("❌"));
        assertTrue(answer.contains("invalide ou expiré"));
    }

    @Test
    void aMalformedCodeIsRefusedWithoutCallingCreditService() {
        for (String text : new String[]{"/lier abc", "/lier 12345", "/lier 1234567", "/lier 12 34 56", "/lier 123456 789", "/lier ';--"}) {
            assertEquals(TelegramCommands.CODE_FORMAT, commands.handle(1, text).orElseThrow(), text);
        }
        assertEquals(TelegramCommands.LINK_USAGE, commands.handle(1, "/lier").orElseThrow());
        assertEquals(TelegramCommands.LINK_USAGE, commands.handle(1, "/lier   ").orElseThrow());
        verify(credit, never()).linkTelegramAccount(anyLong(), anyString());
    }

    @Test
    void theCommandMayCarryTheNameOfTheBot_andAnyCase() {
        when(credit.linkTelegramAccount(7, "654321")).thenReturn(new LinkResult(true, "ok", "client1"));

        assertTrue(commands.handle(7, "/lier@ebank_bot 654321").orElseThrow().startsWith("✅"));
        assertTrue(commands.handle(7, "/LIER 654321").orElseThrow().startsWith("✅"));
        assertTrue(commands.handle(7, "  /link 654321  ").orElseThrow().startsWith("✅"));
    }

    @Test
    void whenCreditServiceIsDown_theUserGetsAFriendlyMessage() {
        when(credit.linkTelegramAccount(anyLong(), anyString())).thenThrow(new CreditServiceUnavailableException("down", null));

        assertEquals(TelegramCommands.UNAVAILABLE, commands.handle(1, "/lier 123456").orElseThrow());
    }

    @Test
    void anUnknownCommandIsAnsweredByTheBot_notGivenToTheAssistant() {
        assertEquals(TelegramCommands.UNKNOWN, commands.handle(1, "/supprimer tout").orElseThrow());
        assertEquals(TelegramCommands.UNKNOWN, commands.handle(1, "/").orElseThrow());
        verifyNoInteractions(credit);
    }

    // ---- credit conversation ----

    @Test
    void creditStartsTheConversation_andAnnulerDropsIt() {
        when(conversation.start(42)).thenReturn("Quel montant ?");
        when(conversation.cancel(42)).thenReturn("Demande annulée.");

        assertEquals("Quel montant ?", commands.handle(42, "/credit").orElseThrow());
        assertEquals("Demande annulée.", commands.handle(42, "/annuler").orElseThrow());
        assertEquals("Quel montant ?", commands.handle(42, "/credit@ebank_bot").orElseThrow());
    }

    @Test
    void whileAConversationIsActive_theMessagesAreItsAnswers_notTheAssistants() {
        when(conversation.isActive(42)).thenReturn(true);
        when(conversation.answer(42, "15000")).thenReturn("Sur quelle durée ?");

        assertEquals("Sur quelle durée ?", commands.handle(42, "  15000 ").orElseThrow());
    }

    @Test
    void withoutAConversation_anOrdinaryMessageStillGoesToTheAssistant() {
        when(conversation.isActive(42)).thenReturn(false);

        assertEquals(Optional.empty(), commands.handle(42, "Quels sont les clients ?"));
        verify(conversation, never()).answer(anyLong(), anyString());
    }

    @Test
    void anotherCommandDoesNotDisturbTheConversation() {
        commands.handle(42, "/aide");

        verify(conversation, never()).cancel(anyLong());
        verify(conversation, never()).start(anyLong());
    }

    @Test
    void theHelpMentionsTheCreditCommands() {
        String help = commands.handle(1, "/aide").orElseThrow();
        assertTrue(help.contains("/credit") && help.contains("/annuler"));
    }

    // ---- tracking ----

    @Test
    void theTrackingCommandsAreAnsweredByCode_withTheTelegramIdentityOfTheSender() {
        when(tracking.list(42)).thenReturn("liste");
        when(tracking.detail(42, "CR-ABCD2345")).thenReturn("détail");

        assertEquals("liste", commands.handle(42, "/mes_demandes").orElseThrow());
        assertEquals("liste", commands.handle(42, "/demandes").orElseThrow());
        assertEquals("liste", commands.handle(42, "/mes_demandes@ebank_bot").orElseThrow());
        assertEquals("détail", commands.handle(42, "/statut CR-ABCD2345").orElseThrow());
        verifyNoInteractions(credit);
    }

    @Test
    void theHelpMentionsTheTrackingCommands() {
        String help = commands.handle(1, "/aide").orElseThrow();
        assertTrue(help.contains("/mes_demandes") && help.contains("/statut"));
    }

    @Test
    void aTrackingCommandWorksWhileACreditConversationIsActive_andDoesNotDisturbIt() {
        when(conversation.isActive(42)).thenReturn(true);
        when(tracking.list(42)).thenReturn("liste");

        assertEquals("liste", commands.handle(42, "/mes_demandes").orElseThrow());
        verify(conversation, never()).answer(anyLong(), anyString());
        verify(conversation, never()).cancel(anyLong());
    }
}
