package org.aichazeroual.creditservice.telegram;

/**
 * Answer of the MCP tool that files a credit request for a Telegram user.
 *
 * @param submitted true when the request is registered (also when the same attempt was already registered)
 * @param reference reference of the request when submitted, otherwise null
 * @param status    PENDING when submitted, otherwise null
 * @param message   what the bot can tell the user (French)
 */
public record SubmitResult(boolean submitted, String reference, String status, String message) {
}
