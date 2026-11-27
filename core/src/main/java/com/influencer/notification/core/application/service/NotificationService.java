package com.influencer.notification.core.application.service;

import com.influencer.notification.core.application.port.in.GetNotificationQuery;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Luu lich su thong bao va delivery outbox trong cung transaction cua caller.
 *
 * <p>Khong goi FCM/SMTP tai day. Worker ngoai transaction xu ly tung recipient,
 * giu nguyen deliveryId qua retry de provider/client co the dedupe.</p>
 */
public class NotificationService implements SendNotificationUseCase, GetNotificationQuery {

    private final NotificationRepositoryPort notifications;
    private final DeviceTokenRepositoryPort deviceTokens;
    private final NotificationDeliveryOutboxPort deliveryOutbox;
    private final Clock clock;

    public NotificationService(NotificationRepositoryPort notifications,
                               DeviceTokenRepositoryPort deviceTokens,
                               NotificationDeliveryOutboxPort deliveryOutbox,
                               Clock clock) {
        this.notifications = Objects.requireNonNull(notifications, "notifications");
        this.deviceTokens = Objects.requireNonNull(deviceTokens, "deviceTokens");
        this.deliveryOutbox = Objects.requireNonNull(deliveryOutbox, "deliveryOutbox");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public SendResult send(SendCommand command) {
        Objects.requireNonNull(command.userId(), "userId");
        if (command.title() == null || command.title().isBlank()) {
            throw new IllegalArgumentException("title is required");
        }
        if (command.body() == null || command.body().isBlank()) {
            throw new IllegalArgumentException("body is required");
        }
        String dataJson = toJson(command.data());
        Notification saved = notifications.save(
                Notification.create(command.userId(), command.title(), command.body(),
                        command.type(), dataJson, clock.instant()));

        List<NotificationDelivery> deliveries = new ArrayList<>();
        deviceTokens.findAllByUserId(command.userId()).stream()
                .map(deviceToken -> deviceToken.getToken().strip())
                .distinct()
                .map(token -> NotificationDelivery.create(saved.getId(),
                        NotificationChannel.PUSH, token, clock.instant()))
                .forEach(deliveries::add);
        if (command.email() != null && !command.email().isBlank()) {
            deliveries.add(NotificationDelivery.create(saved.getId(),
                    NotificationChannel.EMAIL, command.email(), clock.instant()));
        }
        if (!deliveries.isEmpty()) {
            deliveryOutbox.enqueueAll(deliveries);
        }
        String status = deliveries.isEmpty() ? "IN_APP_ONLY" : "QUEUED";
        return new SendResult(0, 0, saved.getId(), deliveries.size(), status);
    }

    @Override
    public NotificationPage list(UUID userId, int page, int size) {
        Objects.requireNonNull(userId, "userId");
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        List<Notification> content = notifications.findByUserId(
                userId, safePage * safeSize, safeSize);
        return new NotificationPage(content, notifications.countByUserId(userId), safePage, safeSize);
    }

    @Override
    public Notification markRead(UUID userId, UUID notificationId) {
        Objects.requireNonNull(userId, "userId");
        Notification notification = notifications.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found"));
        notification.markRead();
        return notifications.save(notification);
    }

    @Override
    public long unreadCount(UUID userId) {
        return notifications.countUnreadByUserId(userId);
    }

    @Override
    public void markAllRead(UUID userId) {
        int page = 0;
        List<Notification> batch;
        do {
            batch = notifications.findByUserId(userId, page * 100, 100);
            for (Notification n : batch) {
                n.markRead();
                notifications.save(n);
            }
            page++;
        } while (batch.size() == 100);
    }

    /** JSON toan bo String-String — core khong dung Jackson (pure Java). */
    private static String toJson(Map<String, String> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : data.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escape(entry.getKey())).append("\":\"")
                    .append(escape(entry.getValue() == null ? "" : entry.getValue()))
                    .append('"');
        }
        return sb.append('}').toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
