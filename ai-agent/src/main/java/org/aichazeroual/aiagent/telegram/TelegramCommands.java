package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.LinkResult;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The commands of the Telegram bot (messages that start with "/"). They are handled by code, never by the language
 * model: a command acts on the account of the person who typed it, with the Telegram identity that Telegram
 * itself gives to the bot.
 */
@Component
public class TelegramCommands {
    static final String WELCOME = "Bonjour ! Je suis l'assistant e-banking.\n"
            + "Pour associer ce compte Telegram à votre compte E-Bank : générez un code dans l'application web "
            + "(menu « Telegram »), puis envoyez /lier suivi du code, par exemple /lier 123456.\n"
            + "Ensuite /credit permet de déposer une demande de crédit et /mes_demandes de suivre vos demandes. Tapez /aide pour la liste des commandes.";
    static final String HELP = "Commandes :\n/lier CODE : associer ce compte Telegram à votre compte E-Bank\n"
            + "/credit : déposer une demande de crédit (montant, durée, confirmation)\n"
            + "/mes_demandes : voir l'état de vos demandes de crédit\n"
            + "/statut CR-XXXXXXXX : le détail d'une de vos demandes\n"
            + "/annuler : abandonner la demande en cours\n/aide : afficher cette aide";
    static final String LINK_USAGE = "Pour associer votre compte : générez un code dans l'application web "
            + "(menu « Telegram »), puis envoyez /lier suivi du code, par exemple /lier 123456.";
    static final String CODE_FORMAT = "Le code doit contenir exactement 6 chiffres. Exemple : /lier 123456";
    static final String UNAVAILABLE = "Le service de crédit est momentanément indisponible. Réessayez dans un instant.";
    static final String UNKNOWN = "Commande inconnue. Tapez /aide pour la liste des commandes.";

    // "/lier", "/lier 123456", "/lier@mon_bot 123456"
    private static final Pattern COMMAND = Pattern.compile("^/([a-zA-Z_]+)(?:@\\w+)?(?:\\s+(.*))?$", Pattern.DOTALL);
    private static final Pattern CODE = Pattern.compile("\\d{6}");

    private final CreditGateway credit;
    private final CreditConversation conversation;
    private final RequestTracking tracking;

    public TelegramCommands(CreditGateway credit, CreditConversation conversation, RequestTracking tracking) {
        this.credit = credit;
        this.conversation = conversation;
        this.tracking = tracking;
    }

    /**
     * @return the answer to send when the text is a command, or empty when it is an ordinary message (which is then
     *         given to the assistant)
     */
    public Optional<String> handle(long telegramUserId, String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("/")) {
            // while a credit request is being filed, the messages are the answers to its questions (never the assistant's)
            return conversation.isActive(telegramUserId) ? Optional.of(conversation.answer(telegramUserId, trimmed)) : Optional.empty();
        }
        Matcher m = COMMAND.matcher(trimmed);
        if (!m.matches()) {
            return Optional.of(UNKNOWN);
        }
        String argument = m.group(2) == null ? "" : m.group(2).trim();
        return Optional.of(switch (m.group(1).toLowerCase()) {
            case "start" -> WELCOME;
            case "aide", "help" -> HELP;
            case "lier", "link" -> link(telegramUserId, argument);
            case "credit" -> conversation.start(telegramUserId);
            case "mes_demandes", "demandes" -> tracking.list(telegramUserId);
            case "statut" -> tracking.detail(telegramUserId, argument);
            case "annuler", "cancel" -> conversation.cancel(telegramUserId);
            default -> UNKNOWN;
        });
    }

    private String link(long telegramUserId, String argument) {
        if (argument.isEmpty()) {
            return LINK_USAGE;
        }
        if (!CODE.matcher(argument).matches()) {
            return CODE_FORMAT;
        }
        try {
            LinkResult result = credit.linkTelegramAccount(telegramUserId, argument);
            return (result.linked() ? "✅ " : "❌ ") + result.message();
        } catch (CreditServiceUnavailableException e) {
            return UNAVAILABLE;
        }
    }
}
