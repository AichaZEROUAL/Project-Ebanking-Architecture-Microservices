package org.aichazeroual.notificationservice.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * "Your credit request was accepted / refused", created from a CREDIT_REQUEST_DECIDED event.
 * The unique constraint on {@code eventId} guarantees one notification per event, even if the same event is
 * received several times or by two consumers at once.
 */
@Entity
@Table(name = "notification",
        indexes = @Index(name = "idx_notification_recipient", columnList = "recipientId,createdAt"))
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identifier of the Kafka event this notification comes from. */
    @Column(nullable = false, unique = true, updatable = false)
    private String eventId;

    /** Verified identity of the customer (the "sub" of its Keycloak token), copied from the event. */
    @Column(nullable = false, updatable = false)
    private String recipientId;

    @Column(nullable = false, updatable = false)
    private String reference;

    /** ACCEPTED or REFUSED. */
    @Column(nullable = false, updatable = false)
    private String decision;

    @Column(length = 1000, updatable = false)
    private String reason;

    @Column(precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(updatable = false)
    private int durationMonths;

    @Column(updatable = false)
    private String decidedBy;

    /** When the advisor decided (from the event). */
    @Column(updatable = false)
    private Instant decidedAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    protected Notification() {
        // for JPA
    }

    public Notification(String eventId, String recipientId, String reference, String decision, String reason,
                        BigDecimal amount, int durationMonths, String decidedBy, Instant decidedAt, Instant createdAt) {
        this.eventId = eventId;
        this.recipientId = recipientId;
        this.reference = reference;
        this.decision = decision;
        this.reason = reason;
        this.amount = amount;
        this.durationMonths = durationMonths;
        this.decidedBy = decidedBy;
        this.decidedAt = decidedAt;
        this.createdAt = createdAt;
        this.read = false;
    }

    public void markRead() {
        this.read = true;
    }

    public Long getId() { return id; }
    public String getEventId() { return eventId; }
    public String getRecipientId() { return recipientId; }
    public String getReference() { return reference; }
    public String getDecision() { return decision; }
    public String getReason() { return reason; }
    public BigDecimal getAmount() { return amount; }
    public int getDurationMonths() { return durationMonths; }
    public String getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public boolean isRead() { return read; }
}
