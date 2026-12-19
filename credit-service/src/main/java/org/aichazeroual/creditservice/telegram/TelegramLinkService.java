package org.aichazeroual.creditservice.telegram;

import org.aichazeroual.creditservice.service.Requester;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Associates a Telegram account with a customer identity. The proof is a code that the customer obtains while
 * signed in to Angular (so its identity is verified by Keycloak) and sends to the bot.
 */
@Service
@Transactional
public class TelegramLinkService {
    private static final Logger log = LoggerFactory.getLogger(TelegramLinkService.class);
    private static final Pattern CODE_FORMAT = Pattern.compile("\\d{6}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TelegramLinkCodeRepository codes;
    private final TelegramLinkRepository links;
    private final LinkAttemptLimiter limiter;
    private final Clock clock;
    private final Duration codeValidity;

    public TelegramLinkService(TelegramLinkCodeRepository codes, TelegramLinkRepository links, LinkAttemptLimiter limiter,
                               Clock clock, @Value("${app.telegram.code-validity-minutes:10}") long codeValidityMinutes) {
        this.codes = codes;
        this.links = links;
        this.limiter = limiter;
        this.clock = clock;
        this.codeValidity = Duration.ofMinutes(codeValidityMinutes);
    }

    /** A new code for the customer; the previous unused codes of this customer stop working. */
    public TelegramLinkCode generateCode(Requester customer) {
        Instant now = clock.instant();
        codes.deleteExpiredBefore(now.minus(Duration.ofHours(1)));   // housekeeping
        codes.deleteAll(codes.findByRequesterIdAndUsedAtIsNull(customer.id()));
        String code;
        do {
            code = String.format("%06d", RANDOM.nextInt(1_000_000));
        } while (activeCode(code, now).isPresent());   // two customers never share a usable code
        return codes.save(new TelegramLinkCode(code, customer.id(), customer.username(), now, now.plus(codeValidity)));
    }

    @Transactional(readOnly = true)
    public Optional<TelegramLink> statusOf(Requester customer) {
        return links.findByRequesterId(customer.id());
    }

    public void unlink(Requester customer) {
        links.findByRequesterId(customer.id()).ifPresent(links::delete);
        codes.deleteAll(codes.findByRequesterIdAndUsedAtIsNull(customer.id()));
    }

    /** The identity linked to a Telegram account, if any. */
    @Transactional(readOnly = true)
    public Optional<TelegramLink> findByTelegramUser(long telegramUserId) {
        return links.findByTelegramUserId(telegramUserId);
    }

    /**
     * Called by the bot (through MCP) with the code a Telegram user typed. The newest link always wins: a Telegram
     * account moves to the new identity, and an identity moves to the new Telegram account.
     */
    public LinkResult link(long telegramUserId, String rawCode) {
        long wait = limiter.minutesToWait(telegramUserId);
        if (wait > 0) {
            log.warn("Telegram account {} blocked after too many wrong codes", telegramUserId);
            return new LinkResult(false, "Trop de codes erronés. Réessayez dans " + wait + " minute(s).", null);
        }
        String code = rawCode == null ? "" : rawCode.trim();
        Instant now = clock.instant();
        Optional<TelegramLinkCode> match = CODE_FORMAT.matcher(code).matches() ? activeCode(code, now) : Optional.empty();
        if (match.isEmpty()) {
            limiter.recordFailure(telegramUserId);
            return new LinkResult(false, "Code invalide ou expiré. Générez un nouveau code dans l'application web.", null);
        }
        TelegramLinkCode used = match.get();
        used.markUsed(now);   // single use
        links.findByTelegramUserId(telegramUserId).ifPresent(links::delete);
        links.findByRequesterId(used.getRequesterId()).ifPresent(links::delete);
        links.flush();   // the deletions must reach the database before the insert (unique columns)
        links.save(new TelegramLink(telegramUserId, used.getRequesterId(), used.getRequesterUsername(), now));
        limiter.clear(telegramUserId);
        log.info("Telegram account {} linked to {}", telegramUserId, used.getRequesterUsername());
        return new LinkResult(true, "Votre compte Telegram est maintenant associé à votre compte E-Bank (" + used.getRequesterUsername() + ").",
                used.getRequesterUsername());
    }

    private Optional<TelegramLinkCode> activeCode(String code, Instant now) {
        return codes.findByCodeAndUsedAtIsNull(code).stream().filter(c -> c.isUsable(now)).findFirst();
    }
}
