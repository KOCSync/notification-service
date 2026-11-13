package com.influencer.notification.core.domain.exception;

/** Device token da ton tai — api layer map NOTI_002 (400). */
public class DuplicateDeviceTokenException extends DomainException {

    public DuplicateDeviceTokenException(String message) {
        super(message);
    }
}
