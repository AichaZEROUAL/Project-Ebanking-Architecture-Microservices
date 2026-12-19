package org.aichazeroual.creditservice.telegram;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * A one-time code, shown to a signed-in customer in Angular, that proves to the bot which E-Bank identity a
 * Telegram account belongs to. Valid for a few minutes, usable once.
 */
@Entity
@Table(name = "telegram_link_code", indexes = {
        @Index(name = "idx_link_code", columnList = "code"),
        @Index(name = "idx_link_code_owner", columnList = "requesterId")
})
public class TelegramLinkCode {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false, length = 6)
    private String code;

    @Column(nullable = false, updatable = false)
    private String requesterId;

    @Column(nullable = false, updatable = false)
    private String requesterUsername;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    private Instant usedAt;

    protected TelegramLinkCode() {
        // for JPA
    }

    public TelegramLinkCode(String code, String requesterId, String requesterUsername, Instant createdAt, Instant expiresAt) {
        this.code = code;
        this.requesterId = requesterId;
        this.requesterUsername = requesterUsername;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now) {
        return usedAt == null && now.isBefore(expiresAt);
    }

    public void markUsed(Instant when) {
        this.usedAt = when;
    }

    public String getCode() { return code; }
    public String getRequesterId() { return requesterId; }
    public String getRequesterUsername() { return requesterUsername; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getUsedAt() { return usedAt; }
}
