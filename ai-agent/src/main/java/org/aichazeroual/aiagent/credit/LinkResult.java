package org.aichazeroual.aiagent.credit;

/** Answer of credit-service to a link attempt (same shape as the JSON of its MCP tool). */
public record LinkResult(boolean linked, String message, String username) {
}
