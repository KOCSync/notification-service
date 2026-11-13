package com.influencer.notification.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Durable intent to deliver one notification through one channel/recipient. */
public record NotificationDelivery(UUID deliveryId,
                                   UUID notificationId,
                                   NotificationChannel channel,
                                   String recipient,
                                   Instant createdAt) {

    public NotificationDelivery {
        Objects.requireNonNull(deliveryId, "deliveryId");
        Objects.requireNonNull(notificationId, "notificationId");
        Objects.requireNonNull(channel, "channel");
        Objects.requireNonNull(createdAt, "createdAt");
        if (recipient == null || recipient.isBlank()) {
            throw new IllegalArgumentException("recipient is required");
        }
        recipient = recipient.strip();
    }

    public static NotificationDelivery create(UUID notificationId,
                                              NotificationChannel channel,
                                              String recipient,
                                              Instant now) {
        return new NotificationDelivery(UUID.randomUUID(), notificationId, channel, recipient, now);
    }
}
