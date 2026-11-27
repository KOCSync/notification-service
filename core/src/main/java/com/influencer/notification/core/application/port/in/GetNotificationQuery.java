package com.influencer.notification.core.application.port.in;

import com.influencer.notification.core.domain.model.Notification;

import java.util.List;
import java.util.UUID;

/** Doc lich su thong bao cua user (phant trang + danh dau da doc). */
public interface GetNotificationQuery {

    /** Phan trang don gian — page 0-based. */
    NotificationPage list(UUID userId, int page, int size);

    /**
     * Danh dau da doc — chi cho phep notification cua user goi;
     * khong tim thay / khong thuoc user -> NotificationNotFoundException.
     */
    Notification markRead(UUID userId, UUID notificationId);

    /** So thong bao chua doc cua user. */
    long unreadCount(UUID userId);

    /** Danh dau tat ca thong bao cua user la da doc. */
    void markAllRead(UUID userId);

    record NotificationPage(List<Notification> content, long totalElements, int page, int size) {
    }
}
