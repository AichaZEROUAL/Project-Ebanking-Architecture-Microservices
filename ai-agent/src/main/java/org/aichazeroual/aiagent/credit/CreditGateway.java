package org.aichazeroual.aiagent.credit;

import java.math.BigDecimal;

/**
 * What the Telegram bot asks of credit-service, through MCP. These calls are made by the code of the bot with the
 * identity it verified itself: they are never offered as tools to the language model.
 */
public interface CreditGateway {

    /** Links the Telegram account to the customer who generated {@code code} in the web application. */
    LinkResult linkTelegramAccount(long telegramUserId, String code);

    /** Is this Telegram account linked to a customer? */
    LinkStatus telegramLinkStatus(long telegramUserId);

    /**
     * Files a credit request for the customer linked to this Telegram account. It must only be called after the
     * customer explicitly confirmed. Repeating the call with the same {@code confirmationId} (after a lost answer)
     * never files a second request: credit-service returns the one already registered.
     */
    SubmitResult submitCreditRequest(long telegramUserId, BigDecimal amount, int durationMonths, String confirmationId);
}
