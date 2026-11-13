package com.influencer.notification.core.domain.exception;

/** Khong du quyen (X-Internal-Secret sai / khong thuoc user) — 403. */
public class OperationNotPermittedException extends DomainException {

    public OperationNotPermittedException(String message) {
        super(message);
    }
}
