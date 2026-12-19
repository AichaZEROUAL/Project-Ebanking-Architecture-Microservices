package org.aichazeroual.aiagent.credit;

/** One request of the customer; {@code found} is false for an unknown reference and for another customer's request. */
public record MyRequestResult(boolean linked, boolean found, String message, RequestSummary request) {
}
