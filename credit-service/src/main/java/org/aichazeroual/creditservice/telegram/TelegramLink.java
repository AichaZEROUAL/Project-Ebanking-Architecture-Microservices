package org.aichazeroual.creditservice.telegram;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** A Telegram account associated with a verified E-Bank identity. One account for one identity, and vice versa. */
@Entity
@Table(name = "telegram_link")
public class TelegramLink {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, updatable = false)
    private Long telegramUserId;

    /** The "sub" of the Keycloak token of the customer who proved the link from Angular. */
    @Column(nullable = false, unique = true, updatable = false)
    private String requesterId;

    @Column(nullable = false, updatable = false)
    private String requesterUsername;

    @Column(nullable = false, updatable = false)
    private Instant linkedAt;

    protected TelegramLink() {
        // for JPA
    }

    public TelegramLink(Long telegramUserId, String requesterId, String requesterUsername, Instant linkedAt) {
        this.telegramUserId = telegramUserId;
        this.requesterId = requesterId;
        this.requesterUsername = requesterUsername;
        this.linkedAt = linkedAt;
    }

    public Long getTelegramUserId() { return telegramUserId; }
    public String getRequesterId() { return requesterId; }
    public String getRequesterUsername() { return requesterUsername; }
    public Instant getLinkedAt() { return linkedAt; }
}
