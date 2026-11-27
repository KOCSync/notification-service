package com.influencer.notification.api.web;

import com.influencer.notification.api.web.dto.NotificationPageResponse;
import com.influencer.notification.api.web.dto.NotificationResponse;
import com.influencer.notification.core.application.port.in.GetNotificationQuery;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Lich su thong bao cua user dang dang nhap (JWT `sub`). */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final GetNotificationQuery query;

    public NotificationController(GetNotificationQuery query) {
        this.query = query;
    }

    @GetMapping
    public NotificationPageResponse list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return NotificationPageResponse.from(query.list(userId, page, size));
    }

    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return NotificationResponse.from(query.markRead(userId, id));
    }

    @GetMapping("/unread-count")
    public long unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return query.unreadCount(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/read-all")
    public void markAllRead(@AuthenticationPrincipal Jwt jwt) {
        query.markAllRead(UUID.fromString(jwt.getSubject()));
    }
}