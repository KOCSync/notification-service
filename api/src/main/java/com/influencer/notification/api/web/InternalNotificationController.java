package com.influencer.notification.api.web;

import com.influencer.notification.api.web.dto.SendNotificationRequest;
import com.influencer.notification.api.web.dto.SendNotificationResponse;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.domain.exception.OperationNotPermittedException;
import com.influencer.notification.core.domain.model.NotificationType;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Internal API DUY NHAT — cac service khac (koc/business) goi push.
 * Guard X-Internal-Secret constant-time (cung pattern kyc-service).
 */
@RestController
@RequestMapping("/api/v1/internal/notifications")
public class InternalNotificationController {

    private final byte[] internalSecret;
    private final SendNotificationUseCase useCase;

    public InternalNotificationController(@Value("${app.internal.secret}") String internalSecret,
                                          SendNotificationUseCase useCase) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            // Fail-fast: thieu secret thi internal endpoint mo toang — khong cho khoi dong.
            throw new IllegalStateException(
                    "app.internal.secret (NOTIFICATION_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(StandardCharsets.UTF_8);
        this.useCase = useCase;
    }

    /**
     * type (tuy chon) phai thuoc enum {@link NotificationType} — gia tri la -> 400 REQ_001.
     * email tuy chon — dia chi nhan kenh SMTP; khong co thi chi push/in-app.
     * email sai dinh dang hoac qua 500 ky tu -> KHONG 400: NotificationService bo kenh email
     * (log warn, email da che), van luu in-app + push — cung luat voi duong Kafka.
     */
    @PostMapping("/send")
    public SendNotificationResponse send(
            @Valid @RequestBody SendNotificationRequest request,
            @RequestHeader(name = "X-Internal-Secret", required = false) String secret) {
        assertSecret(secret);
        if (request.type() != null && !request.type().isBlank()) {
            try {
                NotificationType.valueOf(request.type());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown notification type: "
                        + request.type());
            }
        }
        return SendNotificationResponse.from(useCase.send(
                new SendNotificationUseCase.SendCommand(request.userId(), request.title(),
                        request.body(), request.type(), request.data(), request.email())));
    }

    /** So sanh khong theo thoi gian (constant-time) de khong do duoc secret qua timing. */
    private void assertSecret(String secret) {
        if (secret == null
                || !MessageDigest.isEqual(internalSecret, secret.getBytes(StandardCharsets.UTF_8))) {
            throw new OperationNotPermittedException("Invalid internal secret");
        }
    }
}
