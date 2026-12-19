package org.aichazeroual.aiagent.credit;

/** Answer of credit-service to the filing of a credit request (same shape as the JSON of its MCP tool). */
public record SubmitResult(boolean submitted, String reference, String status, String message) {
}
