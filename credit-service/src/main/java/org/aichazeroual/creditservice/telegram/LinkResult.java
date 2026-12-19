package org.aichazeroual.creditservice.telegram;

/**
 * Answer of the link attempt, also returned by the MCP tool to the bot.
 *
 * @param linked   true when the Telegram account is now associated with a customer
 * @param message  what the bot can tell the user (French)
 * @param username the E-Bank username of the customer when linked, otherwise null
 */
public record LinkResult(boolean linked, String message, String username) {
}
