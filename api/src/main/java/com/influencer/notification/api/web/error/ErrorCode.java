package com.influencer.notification.api.web.error;

import org.springframework.http.HttpStatus;

/**
 * Ma loi HTTP cua notification-service.
 * NOTI_001: khong tim thay (404) — NOTI_002: token trung (400).
 * NOTI_003: Firebase loi (502) — NOTI_004: khong du quyen/secret (403).
 * REQ_001: validation (400) — REQ_002: request hong/sai kieu (400).
 * REQ_004: sai HTTP method (405) — REQ_005: Content-Type khong ho tro (415).
 * Duong dan khong ton tai dung NOTI_001 (404).
 */
public enum ErrorCode {

    NOTI_001("NOTI_001", HttpStatus.NOT_FOUND, "Not Found"),
    NOTI_002("NOTI_002", HttpStatus.BAD_REQUEST, "Bad Request"),
    NOTI_003("NOTI_003", HttpStatus.BAD_GATEWAY, "Bad Gateway"),
    NOTI_004("NOTI_004", HttpStatus.FORBIDDEN, "Forbidden"),
    REQ_001("REQ_001", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_002("REQ_002", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_004("REQ_004", HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed"),
    REQ_005("REQ_005", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type"),
    SYS_001("SYS_001", HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");

    private final String code;
    private final HttpStatus status;
    private final String error;

    ErrorCode(String code, HttpStatus status, String error) {
        this.code = code;
        this.status = status;
        this.error = error;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}
