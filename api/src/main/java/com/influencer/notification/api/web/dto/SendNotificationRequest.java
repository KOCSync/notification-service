package com.influencer.notification.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Map;
import java.util.UUID;

/**
 * POST /api/v1/internal/notifications/send — goi boi cac service khac.
 *
 * <p>email TUY CHON: chi dung lam dia chi nhan kenh email SMTP (plain text).
 * Khongo biet dia chi -> bo trong va chi push/in-app.</p>
 */
public record SendNotificationRequest(
        @NotNull(message = "userId is required") UUID userId,
        @NotBlank(message = "title is required") String title,
        @NotBlank(message = "body is required") String body,
        String type,
        String email,
        Map<String, String> data) {
}
