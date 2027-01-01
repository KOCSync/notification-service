package com.influencer.notification.api.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

/**
 * POST /api/v1/internal/notifications/send — goi boi cac service khac.
 *
 * <p>email TUY CHON: chi dung lam dia chi nhan kenh email SMTP (plain text).
 * Khongo biet dia chi -> bo trong va chi push/in-app.</p>
 *
 * <p>Gioi han do dai khop cot DB: notifications.title varchar(200),
 * notification_delivery_outbox.recipient varchar(500).</p>
 */
public record SendNotificationRequest(
        @NotNull(message = "userId is required") UUID userId,
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must be at most 200 characters") String title,
        @NotBlank(message = "body is required") String body,
        String type,
        @Email(message = "email must be a valid email address")
        @Size(max = 500, message = "email must be at most 500 characters") String email,
        Map<String, String> data) {

    /** email rong/chi khoang trang = khong gui email (giu hanh vi cu); co gia tri thi bo khoang trang 2 dau. */
    public SendNotificationRequest {
        email = email == null || email.isBlank() ? null : email.strip();
    }
}
