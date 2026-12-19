package org.aichazeroual.creditservice.service;

import org.aichazeroual.creditservice.domain.Channel;

import java.time.Instant;
import java.util.Map;

/**
 * Indicators of the advisor's dashboard for the requests filed in a period. Both channels (Angular,
 * Telegram) feed the same figures.
 *
 * @param averageDecisionDelaySeconds average time between the filing and the decision of the requests
 *                                    already decided; null when none has been decided yet
 */
public record CreditStats(Instant from, Instant to, long total, long pending, long accepted, long refused,
                          Long averageDecisionDelaySeconds, Map<Channel, Long> byChannel) {
}
