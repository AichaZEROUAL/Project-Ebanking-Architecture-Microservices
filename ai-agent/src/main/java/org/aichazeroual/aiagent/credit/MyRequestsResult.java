package org.aichazeroual.aiagent.credit;

import java.util.List;

/** The requests of the customer linked to a Telegram account, most recent first. */
public record MyRequestsResult(boolean linked, String message, int total, List<RequestSummary> requests) {
}
