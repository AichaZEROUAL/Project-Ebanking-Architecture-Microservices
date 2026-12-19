package org.aichazeroual.notificationservice.web;

import org.aichazeroual.notificationservice.domain.Notification;

import java.math.BigDecimal;
import java.time.Instant;

public record NotificationResponse(
        Long id,
        String reference,
        String decision,
        String reason,
        BigDecimal amount,
        int durationMonths,
        String decidedBy,
        Instant decidedAt,
        Instant createdAt,
        boolean read) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getReference(), n.getDecision(), n.getReason(), n.getAmount(),
                n.getDurationMonths(), n.getDecidedBy(), n.getDecidedAt(), n.getCreatedAt(), n.isRead());
    }
}
