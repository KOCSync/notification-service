package com.influencer.notification.core.domain.exception;

/** Base exception cua notification-service — api layer map sang ErrorCode. */
public abstract class DomainException extends RuntimeException {

    protected DomainException(String message) {
        super(message);
    }
}
