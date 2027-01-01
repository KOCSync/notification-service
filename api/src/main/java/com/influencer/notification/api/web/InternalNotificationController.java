package com.influencer.notification.api.web;

import com.influencer.notification.api.web.dto.SendNotificationRequest;
import com.influencer.notification.api.web.dto.SendNotificationResponse;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.domain.exception.OperationNotPermittedException;
import com.influencer.notification.core.domain.model.NotificationType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Comparator;
import java.util.Set;

/**
 * Internal API DUY NHAT — cac service khac (koc/business) goi push.
 * Guard X-Internal-Secret constant-time (cung pattern kyc-service).
 */
@RestController
@RequestMapping("/api/v1/internal/notifications")
public class InternalNotificationController {

    private static final Logger log = LoggerFactory.getLogger(InternalNotificationController.class);

    private final byte[] internalSecret;
    private final SendNotificationUseCase useCase;
    private final Validator validator;

    public InternalNotificationController(@Value("${app.internal.secret}") String internalSecret,
                                          SendNotificationUseCase useCase,
                                          Validator validator) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            // Fail-fast: thieu secret thi internal endpoint mo toang — khong cho khoi dong.
            throw new IllegalStateException(
                    "app.internal.secret (NOTIFICATION_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(StandardCharsets.UTF_8);
        this.useCase = useCase;
        this.validator = validator;
    }

    /**
     * type (tuy chon) phai thuoc enum {@link NotificationType} — gia tri la -> 400 REQ_001.
     * email tuy chon — dia chi nhan kenh SMTP; khong co thi chi push/in-app.
     * email sai dinh dang hoac qua 500 ky tu -> KHONG 400: bo kenh email (log warn, email da che),
     * van luu in-app + push.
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
                        request.body(), request.type(), request.data(), usableEmail(request))));
    }

    /** Tra email neu hop le; sai dinh dang / qua dai thi tra null (bo kenh email) va log warn. */
    private String usableEmail(SendNotificationRequest request) {
        String email = request.email();
        if (email == null) {
            return null;
        }
        Set<ConstraintViolation<SendNotificationRequest>> violations =
                validator.validateProperty(request, "email", SendNotificationRequest.EmailChecks.class);
        if (violations.isEmpty()) {
            return email;
        }
        String reason = violations.stream().map(ConstraintViolation::getMessage)
                .sorted(Comparator.naturalOrder()).reduce((a, b) -> a + "; " + b).orElse("invalid");
        log.warn("Bo kenh email cho userId={}: {} (email={})", request.userId(), reason, maskEmail(email));
        return null;
    }

    /**
     * Che email de log: giu toi da 2 ky tu dau + ten mien (neu co), kem do dai.
     * Bo ky tu dieu khien/la de khong chen duoc dong log gia.
     */
    static String maskEmail(String email) {
        int at = email.lastIndexOf('@');
        String local = at >= 0 ? email.substring(0, at) : email;
        String head = safe(local.substring(0, Math.min(2, local.length())));
        // Domain chi giu den ky tu khong hop le dau tien: phan rac phia sau co the chua PII.
        String domain = at >= 0 ? "@" + email.substring(at + 1).replaceFirst("(?s)[^A-Za-z0-9.-].*$", "") : "";
        if (domain.length() > 65) {
            domain = domain.substring(0, 65) + "...";
        }
        return head + "***" + domain + " (len=" + email.length() + ")";
    }

    private static String safe(String s) {
        return s.replaceAll("[^A-Za-z0-9._+-]", "?");
    }

    /** So sanh khong theo thoi gian (constant-time) de khong do duoc secret qua timing. */
    private void assertSecret(String secret) {
        if (secret == null
                || !MessageDigest.isEqual(internalSecret, secret.getBytes(StandardCharsets.UTF_8))) {
            throw new OperationNotPermittedException("Invalid internal secret");
        }
    }
}
