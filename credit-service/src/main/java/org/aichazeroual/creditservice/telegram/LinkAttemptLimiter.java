package org.aichazeroual.creditservice.telegram;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * A code has 6 digits, so a Telegram account must not be allowed to try them all: after a few wrong codes in a short
 * time it is blocked for a while. Failures are counted per Telegram account, in memory.
 */
@Component
public class LinkAttemptLimiter {
    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Map<Long, Deque<Instant>> failures = new HashMap<>();

    public LinkAttemptLimiter(Clock clock,
                              @Value("${app.telegram.max-failed-attempts:5}") int maxFailures,
                              @Value("${app.telegram.attempts-window-minutes:10}") long windowMinutes) {
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.window = Duration.ofMinutes(windowMinutes);
    }

    /** Minutes to wait before another try, or 0 when the account may try. */
    public synchronized long minutesToWait(long telegramUserId) {
        Deque<Instant> recent = recentFailures(telegramUserId);
        if (recent.size() < maxFailures) {
            return 0;
        }
        Duration remaining = Duration.between(clock.instant(), recent.peekFirst().plus(window));
        return Math.max(1, remaining.toMinutes() + 1);
    }

    public synchronized void recordFailure(long telegramUserId) {
        recentFailures(telegramUserId).addLast(clock.instant());
    }

    public synchronized void clear(long telegramUserId) {
        failures.remove(telegramUserId);
    }

    private Deque<Instant> recentFailures(long telegramUserId) {
        Deque<Instant> list = failures.computeIfAbsent(telegramUserId, k -> new ArrayDeque<>());
        Instant limit = clock.instant().minus(window);
        while (!list.isEmpty() && list.peekFirst().isBefore(limit)) {
            list.removeFirst();
        }
        return list;
    }
}
