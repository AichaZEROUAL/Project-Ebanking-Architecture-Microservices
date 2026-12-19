package org.aichazeroual.creditservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "credit_request", indexes = {
        @Index(name = "idx_credit_requester", columnList = "requesterId"),
        @Index(name = "idx_credit_submitted", columnList = "submittedAt")
})
public class CreditRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Public identifier, for example CR-7K3M9QXA. */
    @Column(nullable = false, unique = true, updatable = false)
    private String reference;

    /** Verified identity of the customer: the "sub" claim of its Keycloak token. */
    @Column(nullable = false, updatable = false)
    private String requesterId;

    @Column(nullable = false, updatable = false)
    private String requesterUsername;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private int durationMonths;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CreditStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Channel channel;

    @Column(nullable = false, updatable = false)
    private Instant submittedAt;

    private Instant decidedAt;

    @Column(length = 1000)
    private String decisionReason;

    private String decidedBy;

    /**
     * Identifies one filing attempt of a channel that may repeat a call (the Telegram bot retries when the answer is
     * lost): a second call with the same key returns the request already registered instead of creating another one.
     * Null for the filings that cannot be repeated (Angular).
     */
    @Column(unique = true, updatable = false, length = 100)
    private String idempotencyKey;

    protected CreditRequest() {
        // for JPA
    }

    public CreditRequest(String reference, String requesterId, String requesterUsername,
                         BigDecimal amount, int durationMonths, Channel channel, Instant submittedAt) {
        this.reference = reference;
        this.requesterId = requesterId;
        this.requesterUsername = requesterUsername;
        this.amount = amount;
        this.durationMonths = durationMonths;
        this.channel = channel;
        this.submittedAt = submittedAt;
        this.status = CreditStatus.PENDING;
    }

    public CreditRequest withIdempotencyKey(String key) {
        this.idempotencyKey = key;
        return this;
    }

    /** Records the advisor's decision. A decided request keeps its decision: it can not be decided again. */
    public void decide(CreditStatus decision, String reason, String advisorUsername, Instant when) {
        if (status != CreditStatus.PENDING) {
            throw new IllegalStateException("Request " + reference + " is already " + status);
        }
        if (decision == CreditStatus.PENDING) {
            throw new IllegalArgumentException("A decision is ACCEPTED or REFUSED");
        }
        this.status = decision;
        this.decisionReason = reason;
        this.decidedBy = advisorUsername;
        this.decidedAt = when;
    }

    public Long getId() { return id; }
    public String getReference() { return reference; }
    public String getRequesterId() { return requesterId; }
    public String getRequesterUsername() { return requesterUsername; }
    public BigDecimal getAmount() { return amount; }
    public int getDurationMonths() { return durationMonths; }
    public CreditStatus getStatus() { return status; }
    public Channel getChannel() { return channel; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecisionReason() { return decisionReason; }
    public String getDecidedBy() { return decidedBy; }
    public String getIdempotencyKey() { return idempotencyKey; }
}
