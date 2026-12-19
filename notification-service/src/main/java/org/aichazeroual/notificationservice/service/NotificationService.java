package org.aichazeroual.notificationservice.service;

import org.aichazeroual.notificationservice.domain.Notification;
import org.aichazeroual.notificationservice.kafka.CreditDecisionEvent;
import org.aichazeroual.notificationservice.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@Transactional
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Creates the notification of a decision event, once: an event already seen (same {@code eventId}) is ignored.
     * Two consumers handling the same event at the same time are stopped by the unique constraint, which makes the
     * second save fail with a DataIntegrityViolationException (the caller treats it as a duplicate).
     *
     * @return true when a notification was created, false for a duplicate
     */
    public boolean recordDecision(CreditDecisionEvent event) {
        if (repository.existsByEventId(event.eventId())) {
            log.info("Event {} already processed: no new notification for {}", event.eventId(), event.reference());
            return false;
        }
        repository.saveAndFlush(new Notification(event.eventId(), event.requesterId(), event.reference(),
                event.decision(), event.reason(), event.amount(),
                event.durationMonths() == null ? 0 : event.durationMonths(), event.decidedBy(),
                event.occurredAt(), clock.instant()));
        log.info("Notification created for the request {} ({})", event.reference(), event.decision());
        return true;
    }

    @Transactional(readOnly = true)
    public List<Notification> findOf(String recipientId) {
        return repository.findByRecipientIdOrderByCreatedAtDescIdDesc(recipientId);
    }

    @Transactional(readOnly = true)
    public long countUnread(String recipientId) {
        return repository.countByRecipientIdAndReadFalse(recipientId);
    }

    /** A customer only marks its own notifications as read. */
    public Notification markRead(Long id, String recipientId) {
        Notification notification = repository.findById(id).orElseThrow(() -> new NotificationNotFoundException(id));
        if (!notification.getRecipientId().equals(recipientId)) {
            throw new AccessDeniedException("This notification belongs to another customer");
        }
        notification.markRead();
        return notification;
    }
}
