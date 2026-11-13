package com.influencer.notification.api.web.dto;

import com.influencer.notification.core.domain.model.Notification;

import java.time.Instant;
import java.util.UUID;

/**
 * Notification cho client — {@code data} la JSON string (core khong dung
 * Jackson, tra nguyen cho frontend parse).
 */
public record NotificationResponse(UUID id, String title, String body, String type,
                                   String data, boolean read, Instant createdAt) {

    public static NotificationResponse from(Notification notification) {
        return new NotificationResponse(notification.getId(), notification.getTitle(),
                notification.getBody(), notification.getType(), notification.getData(),
                notification.isRead(), notification.getCreatedAt());
    }
}
