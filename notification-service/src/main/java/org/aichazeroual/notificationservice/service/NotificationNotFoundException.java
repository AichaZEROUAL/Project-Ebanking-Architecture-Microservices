package org.aichazeroual.notificationservice.service;

public class NotificationNotFoundException extends RuntimeException {
    public NotificationNotFoundException(Long id) {
        super("Notification " + id + " not found");
    }
}
