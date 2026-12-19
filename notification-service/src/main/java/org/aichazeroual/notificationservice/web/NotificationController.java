package org.aichazeroual.notificationservice.web;

import org.aichazeroual.notificationservice.service.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** A customer only sees its own notifications: the recipient is the identity of the access token. */
@RestController
@RequestMapping("/notifications")
public class NotificationController {
    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    @GetMapping("/mine")
    public List<NotificationResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.findOf(jwt.getSubject()).stream().map(NotificationResponse::from).toList();
    }

    @GetMapping("/mine/unread-count")
    public Map<String, Long> unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return Map.of("unread", service.countUnread(jwt.getSubject()));
    }

    @PostMapping("/{id}/read")
    public NotificationResponse markRead(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return NotificationResponse.from(service.markRead(id, jwt.getSubject()));
    }
}
