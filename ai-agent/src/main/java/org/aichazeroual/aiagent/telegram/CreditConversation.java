package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.LinkStatus;
import org.aichazeroual.aiagent.credit.SubmitResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The conversation that files a credit request from Telegram: amount, duration, summary, then an explicit "oui".
 *
 * <p>It is a small state machine written in code, not a prompt: nothing is sent to credit-service before the
 * customer has answered "oui" to the summary of THIS conversation. A conversation left unfinished (the customer
 * stops answering, says "non", or waits more than the time limit) files nothing. The customer is the one linked to the
 * Telegram account that writes, as given by Telegram, never a name typed in the chat.
 */
@Component
public class CreditConversation {
    static final String ASK_AMOUNT = "Quel montant souhaitez-vous emprunter (en MAD) ? Par exemple : 15000";
    static final String ASK_DURATION = "Sur quelle durée, en mois ? Par exemple : 36 (ou « 3 ans »).";
    static final String NOT_LINKED = "Pour déposer une demande depuis Telegram, associez d'abord ce compte à votre compte E-Bank : "
            + "générez un code dans l'application web (menu « Telegram »), puis envoyez /lier suivi du code.";
    static final String UNAVAILABLE_START = "Le service de crédit est momentanément indisponible. Réessayez dans un instant avec /credit.";
    static final String CANCELLED = "Demande annulée. Aucune demande n'a été enregistrée.";
    static final String NOTHING_TO_CANCEL = "Aucune demande en cours. Tapez /credit pour en déposer une.";
    static final String EXPIRED = "Cette demande n'a pas été confirmée à temps : rien n'a été enregistré. Tapez /credit pour recommencer.";
    static final String BAD_AMOUNT = "Je n'ai pas compris le montant. Donnez un nombre en MAD, par exemple : 15000 (ou « annuler »).";
    static final String BAD_DURATION = "Je n'ai pas compris la durée. Donnez un nombre de mois, par exemple : 36, ou « 3 ans » (ou « annuler »).";
    static final String AMOUNT_RANGE = "Le montant doit être compris entre 1 et 10 000 000 MAD. Quel montant souhaitez-vous ?";
    static final String DURATION_RANGE = "La durée doit être comprise entre 1 et 360 mois. Sur quelle durée ?";
    static final String ASK_CONFIRMATION_AGAIN = "Je n'ai pas compris. Répondez « oui » pour confirmer le dépôt de cette demande, ou « non » pour l'annuler.";
    static final String SUBMITTING = "Votre demande est en cours d'enregistrement, un instant...";
    static final String SUBMIT_UNAVAILABLE = "⚠️ Le service de crédit est momentanément indisponible : votre demande n'a PAS été enregistrée. "
            + "Répondez « oui » pour réessayer, ou « non » pour annuler.";

    private static final Set<String> YES = Set.of("oui", "confirmer", "je confirme", "oui je confirme", "oui, je confirme");
    private static final Set<String> NO = Set.of("non", "annuler", "annule", "stop", "non merci");
    private static final Pattern DURATION_MONTHS = Pattern.compile("^(\\d{1,4})\\s*(mois)?$");
    private static final Pattern DURATION_YEARS = Pattern.compile("^(\\d{1,3})\\s*(ans?|années?|annees?)$");
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00", symbols());

    private static DecimalFormatSymbols symbols() {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');   // a plain space: easy to read and to copy
        s.setDecimalSeparator(',');
        return s;
    }

    private enum Step { AMOUNT, DURATION, CONFIRM, SUBMITTING }

    private static final class Session {
        Step step = Step.AMOUNT;
        BigDecimal amount;
        int months;
        String confirmationId;
        Instant lastActivity;
    }

    private final CreditGateway credit;
    private final Clock clock;
    private final Duration timeout;
    private final Map<Long, Session> sessions = new HashMap<>();

    public CreditConversation(CreditGateway credit, Clock clock,
                              @Value("${app.telegram.credit-timeout-minutes:10}") long timeoutMinutes) {
        this.credit = credit;
        this.clock = clock;
        this.timeout = Duration.ofMinutes(timeoutMinutes);
    }

    /** True while a conversation exists for this Telegram user (even a stale one: it must be answered, not forgotten). */
    public synchronized boolean isActive(long telegramUserId) {
        return sessions.containsKey(telegramUserId);
    }

    /** /credit: starts (or restarts) the conversation, if the Telegram account is linked to a customer. */
    public String start(long telegramUserId) {
        LinkStatus status;
        try {
            status = credit.telegramLinkStatus(telegramUserId);   // before any data is collected
        } catch (CreditServiceUnavailableException e) {
            return UNAVAILABLE_START;
        }
        if (!status.linked()) {
            return NOT_LINKED;
        }
        synchronized (this) {
            purgeStale();
            Session session = new Session();
            session.lastActivity = clock.instant();
            sessions.put(telegramUserId, session);   // a previous unfinished conversation is replaced
        }
        return "Bonjour " + status.username() + ". " + ASK_AMOUNT;
    }

    /** /annuler or "non": nothing was filed, the conversation is dropped. */
    public synchronized String cancel(long telegramUserId) {
        return sessions.remove(telegramUserId) == null ? NOTHING_TO_CANCEL : CANCELLED;
    }

    /** The next message of a customer who is in a conversation. */
    public String answer(long telegramUserId, String text) {
        Session session;
        String normalized = normalize(text);
        synchronized (this) {
            session = sessions.get(telegramUserId);
            if (session == null) {
                return NOTHING_TO_CANCEL;
            }
            Instant now = clock.instant();
            if (session.step != Step.SUBMITTING && now.isAfter(session.lastActivity.plus(timeout))) {
                sessions.remove(telegramUserId);   // a forgotten summary can not be confirmed later
                return EXPIRED;
            }
            if (session.step != Step.SUBMITTING) {
                session.lastActivity = now;
            }
            if (NO.contains(normalized) && session.step != Step.SUBMITTING) {
                sessions.remove(telegramUserId);
                return CANCELLED;
            }
            switch (session.step) {
                case AMOUNT -> {
                    BigDecimal amount = parseAmount(text);
                    if (amount == null) {
                        return BAD_AMOUNT;
                    }
                    if (amount.compareTo(BigDecimal.ONE) < 0 || amount.compareTo(new BigDecimal("10000000")) > 0) {
                        return AMOUNT_RANGE;
                    }
                    session.amount = amount;
                    session.step = Step.DURATION;
                    return ASK_DURATION;
                }
                case DURATION -> {
                    Integer months = parseMonths(text);
                    if (months == null) {
                        return BAD_DURATION;
                    }
                    if (months < 1 || months > 360) {
                        return DURATION_RANGE;
                    }
                    session.months = months;
                    session.confirmationId = UUID.randomUUID().toString();   // identifies THIS summary
                    session.step = Step.CONFIRM;
                    return summary(session);
                }
                case SUBMITTING -> {
                    return SUBMITTING;   // a second "oui" while the first is being processed
                }
                case CONFIRM -> {
                    if (!YES.contains(normalized)) {
                        return ASK_CONFIRMATION_AGAIN;   // anything but an explicit "oui" files nothing
                    }
                    session.step = Step.SUBMITTING;   // from now on, other messages can not file it a second time
                }
            }
        }
        return submit(telegramUserId, session);
    }

    /** Explicit "oui" received: the only place where a request is filed. */
    private String submit(long telegramUserId, Session session) {
        SubmitResult result;
        try {
            result = credit.submitCreditRequest(telegramUserId, session.amount, session.months, session.confirmationId);
        } catch (CreditServiceUnavailableException e) {
            synchronized (this) {
                session.step = Step.CONFIRM;   // the same confirmation id is reused: a retry never files twice
                session.lastActivity = clock.instant();
            }
            return SUBMIT_UNAVAILABLE;
        }
        synchronized (this) {
            sessions.remove(telegramUserId);
        }
        if (!result.submitted()) {
            return "❌ " + result.message();
        }
        return "✅ Votre demande est enregistrée.\nRéférence : " + result.reference()
                + "\nMontant : " + money(session.amount) + " sur " + session.months + " mois"
                + "\nStatut : En attente"
                + "\nVous la retrouverez dans l'application web (« Mes demandes »), avec la décision du conseiller.";
    }

    private String summary(Session s) {
        return "Récapitulatif de votre demande :\nMontant : " + money(s.amount) + "\nDurée : " + s.months + " mois\n\n"
                + "Répondez « oui » pour confirmer le dépôt, ou « non » pour annuler. Rien n'est enregistré avant votre confirmation.";
    }

    private void purgeStale() {
        Instant limit = clock.instant().minus(timeout).minus(timeout);
        sessions.values().removeIf(s -> s.step != Step.SUBMITTING && s.lastActivity.isBefore(limit));
    }

    static String money(BigDecimal amount) {
        return MONEY.format(amount) + " MAD";
    }

    /** "oui", "Oui !", " OUI. " -> "oui". */
    static String normalize(String text) {
        return text.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s.!?]+$", "").replaceAll("\\s+", " ");
    }

    /** "15000", "15 000", "15000,50", "15.000,50", "15 000 MAD" -> BigDecimal; null when it is not an amount. */
    static BigDecimal parseAmount(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT)
                .replaceAll("(mad|dhs?|dirhams?)$", "").replaceAll("[\\s\\u00a0\\u202f]", "");
        if (s.contains(",") && s.contains(".")) {
            s = s.replace(".", "").replace(",", ".");           // 15.000,50
        } else if (s.contains(",")) {
            s = s.replace(",", ".");                             // 15000,50
        } else if (s.matches("\\d{1,3}(\\.\\d{3})+")) {
            s = s.replace(".", "");                              // 15.000 (thousands)
        }
        if (!s.matches("\\d{1,10}(\\.\\d{1,2})?")) {
            return null;
        }
        return new BigDecimal(s);
    }

    /** "36", "36 mois", "3 ans" -> months; null when it is not a duration. */
    static Integer parseMonths(String text) {
        String s = text.trim().toLowerCase(Locale.ROOT);
        Matcher months = DURATION_MONTHS.matcher(s);
        if (months.matches()) {
            return Integer.parseInt(months.group(1));
        }
        Matcher years = DURATION_YEARS.matcher(s);
        if (years.matches()) {
            return Integer.parseInt(years.group(1)) * 12;
        }
        return null;
    }
}
