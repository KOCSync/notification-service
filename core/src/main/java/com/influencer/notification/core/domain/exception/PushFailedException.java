package com.influencer.notification.core.domain.exception;

/** Firebase FCM loi — api layer map NOTI_003 (502). */
public class PushFailedException extends DomainException {

    public PushFailedException(String message) {
        super(message);
    }

    public PushFailedException(String message, Throwable cause) {
        super(message);
        initCause(cause);
    }
}
