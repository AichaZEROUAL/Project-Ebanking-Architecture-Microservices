package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.credit.CreditGateway;
import org.aichazeroual.aiagent.credit.CreditServiceUnavailableException;
import org.aichazeroual.aiagent.credit.MyRequestResult;
import org.aichazeroual.aiagent.credit.MyRequestsResult;
import org.aichazeroual.aiagent.credit.RequestSummary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * "Suivi Telegram": a customer follows its own credit requests from the bot (/mes_demandes, /statut CR-XXXXXXXX).
 * The answers come from credit-service, which only returns the requests of the customer linked to the Telegram
 * account that writes (identity given by Telegram, never typed in the chat). Handled by code, never by the assistant.
 */
@Component
public class RequestTracking {
    static final String UNAVAILABLE = "Le service de crédit est momentanément indisponible. Réessayez dans un instant.";
    static final String NO_REQUEST = "Vous n'avez pas encore déposé de demande. Tapez /credit pour en déposer une.";
    static final String STATUS_USAGE = "Indiquez la référence de la demande, par exemple : /statut CR-7K3M9QXA\n"
            + "(vos références sont dans /mes_demandes).";
    static final String NOT_FOUND = "Aucune demande de ce numéro dans votre compte.";

    private static final Map<String, String> STATUS_LABEL = Map.of("PENDING", "⏳ En attente", "ACCEPTED", "✅ Acceptée", "REFUSED", "❌ Refusée");
    private static final Map<String, String> CHANNEL_LABEL = Map.of("ANGULAR", "application web", "TELEGRAM", "Telegram");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final CreditGateway credit;
    private final ZoneId zone;

    public RequestTracking(CreditGateway credit, @Value("${app.time-zone:}") String timeZone) {
        this.credit = credit;
        this.zone = timeZone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(timeZone.trim());
    }

    /** /mes_demandes */
    public String list(long telegramUserId) {
        MyRequestsResult result;
        try {
            result = credit.myCreditRequests(telegramUserId);
        } catch (CreditServiceUnavailableException e) {
            return UNAVAILABLE;
        }
        if (!result.linked()) {
            return result.message();
        }
        if (result.total() == 0 || result.requests().isEmpty()) {
            return NO_REQUEST;
        }
        StringBuilder text = new StringBuilder("Vos demandes de crédit (").append(result.total()).append(") :\n");
        for (RequestSummary r : result.requests()) {
            text.append('\n').append(STATUS_LABEL.getOrDefault(r.status(), r.status())).append(" — ").append(r.reference()).append('\n')
                    .append("   ").append(CreditConversation.money(r.amount())).append(" sur ").append(r.durationMonths())
                    .append(" mois, déposée le ").append(date(r.submittedAt()))
                    .append(" (").append(CHANNEL_LABEL.getOrDefault(r.channel(), r.channel())).append(")\n");
            if (r.decidedAt() != null) {
                text.append("   Décision le ").append(date(r.decidedAt())).append(" : ").append(r.decisionReason()).append('\n');
            }
        }
        if (result.total() > result.requests().size()) {
            text.append("\nLes ").append(result.requests().size()).append(" plus récentes sur ").append(result.total())
                    .append(" sont affichées ; retrouvez les autres dans l'application web.\n");
        }
        return text.append("\nDétail d'une demande : /statut CR-XXXXXXXX").toString();
    }

    /** /statut CR-XXXXXXXX */
    public String detail(long telegramUserId, String reference) {
        if (reference.isBlank()) {
            return STATUS_USAGE;
        }
        MyRequestResult result;
        try {
            result = credit.myCreditRequest(telegramUserId, reference.trim());
        } catch (CreditServiceUnavailableException e) {
            return UNAVAILABLE;
        }
        if (!result.linked()) {
            return result.message();
        }
        if (!result.found()) {
            return NOT_FOUND;   // an unknown reference and another customer's request look exactly the same
        }
        RequestSummary r = result.request();
        StringBuilder text = new StringBuilder("Demande ").append(r.reference()).append('\n')
                .append("Statut : ").append(STATUS_LABEL.getOrDefault(r.status(), r.status())).append('\n')
                .append("Montant : ").append(CreditConversation.money(r.amount())).append(" sur ").append(r.durationMonths()).append(" mois\n")
                .append("Déposée le ").append(date(r.submittedAt())).append(" (").append(CHANNEL_LABEL.getOrDefault(r.channel(), r.channel())).append(")");
        if (r.decidedAt() != null) {
            text.append("\nDécision le ").append(date(r.decidedAt())).append(" : ").append(r.decisionReason());
        } else {
            text.append("\nUn conseiller l'examine : vous verrez ici la décision et son motif.");
        }
        return text.toString();
    }

    private String date(Instant instant) {
        return DATE.format(instant.atZone(zone));
    }
}
