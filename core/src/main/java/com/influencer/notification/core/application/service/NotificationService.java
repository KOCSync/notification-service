package com.influencer.notification.core.application.service;

import com.influencer.notification.core.application.port.in.GetNotificationQuery;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.model.EmailAddresses;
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

    /** System.Logger (JDK) — core khong phu thuoc framework; Spring Boot bridge JUL sang SLF4J. */
    private static final System.Logger log = System.getLogger(NotificationService.class.getName());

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
        String email = usableEmail(command);
        if (email != null) {
            deliveries.add(NotificationDelivery.create(saved.getId(),
                    NotificationChannel.EMAIL, email, clock.instant()));
        }
        if (!deliveries.isEmpty()) {
            deliveryOutbox.enqueueAll(deliveries);
        }
        String status = deliveries.isEmpty() ? "IN_APP_ONLY" : "QUEUED";
        return new SendResult(0, 0, saved.getId(), deliveries.size(), status);
    }

    /**
     * Email dung duoc cho kenh EMAIL, hoac null. Email sai dinh dang / qua 500 ky tu KHONG lam hong
     * thong bao (REST lan Kafka): bo kenh email, log warn voi email da che, van luu in-app + push.
     */
    private static String usableEmail(SendCommand command) {
        String email = EmailAddresses.normalize(command.email());
        if (email == null) {
            return null;
        }
        var reason = EmailAddresses.rejectReason(email);
        if (reason.isEmpty()) {
            return email;
        }
        log.log(System.Logger.Level.WARNING, "Bo kenh email cho userId={0}: {1} (email={2})",
                command.userId(), reason.get(), EmailAddresses.mask(email));
        return null;
    }

    @Override
    public NotificationPage list(UUID userId, int page, int size) {
        Objects.requireNonNull(userId, "userId");
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        // page*size tinh bang long: tran int -> offset am xuong DB. Vuot Integer.MAX_VALUE -> 400.
        long offset = (long) safePage * safeSize;
        if (offset > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("page is too large");
        }
        List<Notification> content = notifications.findByUserId(
                userId, (int) offset, safeSize);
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

    /**
     * Escape chuoi JSON theo RFC 8259 muc 7: dau nhay kep, backslash va moi ky tu dieu khien
     * U+0000..U+001F (truoc day chi escape nhay kep/backslash -> xuong dong, tab lam hong JSON cot data).
     * Tu escape de core giu pure Java (khong Jackson); format luu giu nguyen {"k":"v",...}.
     */
    static String escape(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
