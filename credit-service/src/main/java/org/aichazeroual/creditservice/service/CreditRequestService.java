package org.aichazeroual.creditservice.service;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Business rules of the credit requests, shared by every channel (Angular, Telegram). */
@Service
@Transactional
public class CreditRequestService {
    /** Letters and digits without the look-alikes (0/O, 1/I). */
    private static final String REFERENCE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int REFERENCE_LENGTH = 8;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CreditRequestRepository repository;
    private final Clock clock;

    public CreditRequestService(CreditRequestRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Registers a new request: it gets a reference and the status PENDING. */
    public CreditRequest submit(Requester requester, BigDecimal amount, int durationMonths, Channel channel) {
        CreditRequest request = new CreditRequest(newReference(), requester.id(), requester.username(),
                amount, durationMonths, channel, Instant.now(clock));
        return repository.save(request);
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
        return request;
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
