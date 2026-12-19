package org.aichazeroual.creditservice.telegram;

/** Answer of the MCP tool that tells whether a Telegram account is linked to a customer. */
public record LinkStatusResult(boolean linked, String username) {
}
