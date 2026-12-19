package org.aichazeroual.creditservice.service;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.outbox.OutboxRecorder;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Business rules of the credit requests, shared by every channel (Angular, Telegram). */
@Service
@Transactional
public class CreditRequestService {
    /** Letters and digits without the look-alikes (0/O, 1/I). */
    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int REFERENCE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Instant NO_LIMIT = Instant.parse("3000-01-01T00:00:00Z");

    private final CreditRequestRepository repository;
    private final OutboxRecorder outbox;
    private final Clock clock;

    public CreditRequestService(CreditRequestRepository repository, OutboxRecorder outbox, Clock clock) {
        this.repository = repository;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** Registers a new request: it gets a reference and the status PENDING. */
    public CreditRequest submit(Requester requester, BigDecimal amount, int durationMonths, Channel channel) {
        CreditRequest request = new CreditRequest(newReference(), requester.id(), requester.username(),
                amount, durationMonths, channel, Instant.now(clock));
        CreditRequest saved = repository.save(request);
        outbox.recordCreated(saved);   // same transaction: the event exists if and only if the request does
        return saved;
    }

    /**
     * Same as {@link #submit}, but safe to repeat: when a request with this key already exists it is returned and
     * nothing new is created. Two calls at the same moment end with one request (unique key: the second one fails
     * with a DataIntegrityViolationException, after which {@link #findByIdempotencyKey} gives the winner).
     */
    public CreditRequest submitOnce(Requester requester, BigDecimal amount, int durationMonths, Channel channel, String key) {
        Optional<CreditRequest> existing = repository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            if (!existing.get().getRequesterId().equals(requester.id())) {
                throw new IllegalArgumentException("This idempotency key belongs to another customer");
            }
            return existing.get();
        }
        CreditRequest request = new CreditRequest(newReference(), requester.id(), requester.username(),
                amount, durationMonths, channel, Instant.now(clock)).withIdempotencyKey(key);
        CreditRequest saved = repository.saveAndFlush(request);
        outbox.recordCreated(saved);
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<CreditRequest> findByIdempotencyKey(String key) {
        return repository.findByIdempotencyKey(key);
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> findOwnedBy(Requester requester) {
        return repository.findByRequesterIdOrderBySubmittedAtDesc(requester.id());
    }

    @Transactional(readOnly = true)
    public List<CreditRequest> findAll(CreditStatus statusFilter) {
        return statusFilter == null
                ? repository.findAllByOrderBySubmittedAtDesc()
                : repository.findByStatusOrderBySubmittedAtDesc(statusFilter);
    }

    /** A customer only reads its own requests; an advisor reads any request. */
    @Transactional(readOnly = true)
    public CreditRequest findByReference(String reference, Requester requester, boolean advisor) {
        CreditRequest request = repository.findByReference(reference)
                .orElseThrow(() -> new CreditRequestNotFoundException(reference));
        if (!advisor && !request.getRequesterId().equals(requester.id())) {
            throw new AccessDeniedException("This credit request belongs to another customer");
        }
        return request;
    }

    public CreditRequest decide(String reference, CreditStatus decision, String reason, Requester advisor) {
        CreditRequest request = repository.findByReference(reference)
                .orElseThrow(() -> new CreditRequestNotFoundException(reference));
        if (request.getStatus() != CreditStatus.PENDING) {
            throw new CreditRequestAlreadyDecidedException(reference, request.getStatus().name());
        }
        request.decide(decision, reason.trim(), advisor.username(), Instant.now(clock));
        outbox.recordDecided(request);   // same transaction as the decision
        return request;
    }

    /**
     * Dashboard figures for the requests filed between two dates (both included, in the zone of the server).
     * A missing date means "no limit".
     */
    @Transactional(readOnly = true)
    public CreditStats stats(LocalDate from, LocalDate to) {
        Instant start = from == null ? Instant.EPOCH : from.atStartOfDay(clock.getZone()).toInstant();
        Instant end = to == null ? NO_LIMIT : to.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("the start of the period must not be after its end");
        }

        long pending = 0, accepted = 0, refused = 0;
        for (CreditRequestRepository.StatusCount c : repository.countByStatus(start, end)) {
            switch (c.status()) {
                case PENDING -> pending = c.count();
                case ACCEPTED -> accepted = c.count();
                case REFUSED -> refused = c.count();
            }
        }
        Map<Channel, Long> byChannel = new EnumMap<>(Channel.class);
        for (Channel channel : Channel.values()) {
            byChannel.put(channel, 0L);
        }
        repository.countByChannel(start, end).forEach(c -> byChannel.put(c.channel(), c.count()));

        long totalSeconds = 0;
        List<CreditRequestRepository.DecisionTimes> decided = repository.decisionTimes(start, end);
        for (CreditRequestRepository.DecisionTimes d : decided) {
            totalSeconds += Duration.between(d.submittedAt(), d.decidedAt()).toSeconds();
        }
        Long average = decided.isEmpty() ? null : Math.round((double) totalSeconds / decided.size());

        return new CreditStats(from == null ? null : start, to == null ? null : end.minusSeconds(1),
                pending + accepted + refused, pending, accepted, refused, average, byChannel);
    }

    private String newReference() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder("CR-");
            for (int i = 0; i < REFERENCE_LENGTH; i++) {
                sb.append(REFERENCE_ALPHABET.charAt(RANDOM.nextInt(REFERENCE_ALPHABET.length())));
            }
            String reference = sb.toString();
            if (!repository.existsByReference(reference)) {
                return reference;
            }
        }
        throw new IllegalStateException("Could not generate a unique reference");
    }
}
