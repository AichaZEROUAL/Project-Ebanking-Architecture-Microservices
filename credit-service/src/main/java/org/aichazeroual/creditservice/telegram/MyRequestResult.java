package org.aichazeroual.creditservice.telegram;

/**
 * One request of the customer linked to a Telegram account. {@code found} is false both when the reference does not
 * exist and when it belongs to another customer: the bot can not tell them apart, so it can not be used to guess
 * which references exist.
 */
public record MyRequestResult(boolean linked, boolean found, String message, RequestSummary request) {
}
