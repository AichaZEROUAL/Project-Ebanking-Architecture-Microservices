package org.aichazeroual.aiagent.credit;

/**
 * What the Telegram bot asks of credit-service, through MCP. These calls are made by the code of the bot with the
 * identity it verified itself: they are never offered as tools to the language model.
 */
public interface CreditGateway {

    /** Links the Telegram account to the customer who generated {@code code} in the web application. */
    LinkResult linkTelegramAccount(long telegramUserId, String code);
}
