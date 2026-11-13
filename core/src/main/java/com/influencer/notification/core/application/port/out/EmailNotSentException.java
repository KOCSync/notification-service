package com.influencer.notification.core.application.port.out;

/**
 * Loi tu choi TRUOC khi gui: executor day (tat ca thread ban) nen task khong
 * duoc nhat — chac chan CHUA bat dau gui, retry an toan (khong rui ro trung).
 * Publisher phai kiem tra exception nay TRUOC co gatewayCalled (co da true
 * truoc khi goi deliver()) de di nhanh markFailure thay vi markUncertain.
 */
public class EmailNotSentException extends RuntimeException {

    public EmailNotSentException(String message) {
        super(message);
    }

    public EmailNotSentException(String message, Throwable cause) {
        super(message, cause);
    }
}
