package org.aichazeroual.creditservice.telegram;

import java.util.List;

/**
 * The requests of the customer linked to a Telegram account, most recent first.
 *
 * @param linked   false when the Telegram account is not linked to a customer (then nothing else is filled)
 * @param total    number of requests of the customer
 * @param requests the most recent ones (at most {@code TelegramTools.MAX_LISTED})
 */
public record MyRequestsResult(boolean linked, String message, int total, List<RequestSummary> requests) {
}
