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
            + "Tapez /aide pour la liste des commandes.";
    static final String HELP = "Commandes :\n/lier CODE : associer ce compte Telegram à votre compte E-Bank\n"
            + "/aide : afficher cette aide";
    static final String LINK_USAGE = "Pour associer votre compte : générez un code dans l'application web "
            + "(menu « Telegram »), puis envoyez /lier suivi du code, par exemple /lier 123456.";
    static final String CODE_FORMAT = "Le code doit contenir exactement 6 chiffres. Exemple : /lier 123456";
    static final String UNAVAILABLE = "Le service de crédit est momentanément indisponible. Réessayez dans un instant.";
    static final String UNKNOWN = "Commande inconnue. Tapez /aide pour la liste des commandes.";

    // "/lier", "/lier 123456", "/lier@mon_bot 123456"
    private static final Pattern COMMAND = Pattern.compile("^/([a-zA-Z_]+)(?:@\\w+)?(?:\\s+(.*))?$", Pattern.DOTALL);
    private static final Pattern CODE = Pattern.compile("\\d{6}");

    private final CreditGateway credit;

    public TelegramCommands(CreditGateway credit) {
        this.credit = credit;
    }

    /**
     * @return the answer to send when the text is a command, or empty when it is an ordinary message (which is then
     *         given to the assistant)
     */
    public Optional<String> handle(long telegramUserId, String text) {
        String trimmed = text.trim();
        if (!trimmed.startsWith("/")) {
            return Optional.empty();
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
