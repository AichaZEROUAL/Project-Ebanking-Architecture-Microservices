package org.aichazeroual.notificationservice.repository;

import org.aichazeroual.notificationservice.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    boolean existsByEventId(String eventId);

    List<Notification> findByRecipientIdOrderByCreatedAtDescIdDesc(String recipientId);

    long countByRecipientIdAndReadFalse(String recipientId);
}
