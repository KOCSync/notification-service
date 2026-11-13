package com.influencer.notification.core.domain.exception;

/** Khong tim thay device token / notification (hoac khong thuoc user goi). */
public class NotificationNotFoundException extends DomainException {

    public NotificationNotFoundException(String message) {
        super(message);
    }
}
