package com.influencer.notification.infra.email;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * Cau hinh SMTP (app.email.*). Password CHI doc tu env (EMAIL_PASSWORD) —
 * khong duoc gan khop mac dinh trong application.yml. startTls=true cho Gmail;
 * SMTP gia (greenmail test) bat false. enabled=false (default dev) ->
 * GmailSmtpAdapter chay no-op.
 *
 * <p>Timeouts (ms): connection/read/write mac dinh 5000/10000/10000 — dung
 * cho ca hai gateways van chuyen socket; total-timeout-ms la deadline TONG
 * cho ca lan gui (xem GmailSmtpAdapter — het deadline khong huy loi gui).
 * fromEmail: dia chi From rieng; de rong -> dung username (hanh vi cu).
 * fromName: ten hien thi kem From.</p>
 */
@ConfigurationProperties(prefix = "app.email")
public record EmailProperties(String host, int port, String username,
                              String password, boolean startTls, boolean enabled,
                              int connectionTimeout, int readTimeout, int writeTimeout,
                              int totalTimeoutMs, String fromEmail, String fromName) {

    @ConstructorBinding
    public EmailProperties {
        if (connectionTimeout <= 0) {
            connectionTimeout = 5000;
        }
        if (readTimeout <= 0) {
            readTimeout = 10000;
        }
        if (writeTimeout <= 0) {
            writeTimeout = 10000;
        }
        if (totalTimeoutMs <= 0) {
            totalTimeoutMs = 60000;
        }
        if (fromName == null || fromName.isBlank()) {
            fromName = "Influencer Marketing";
        }
    }

    /** Chữ ký cũ (trước khi thêm timeout/from) — giữ cho test và chỗ gọi cũ. */
    public EmailProperties(String host, int port, String username, String password,
                           boolean startTls, boolean enabled) {
        this(host, port, username, password, startTls, enabled,
                5000, 10000, 10000, 60000, null, "Influencer Marketing");
    }

    public boolean isConfigured() {
        return host != null && !host.isBlank()
                && password != null && !password.isBlank();
    }
}
