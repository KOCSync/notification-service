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
 *
 * <p>email sai dinh dang / qua 500 ky tu KHONG lam hong request: rang buoc email nam o nhom
 * {@link EmailChecks} (khong thuoc Default nen @Valid bo qua); controller tu kiem nhom nay,
 * sai thi bo kenh email, van luu in-app + push.</p>
 */
public record SendNotificationRequest(
        @NotNull(message = "userId is required") UUID userId,
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must be at most 200 characters") String title,
        @NotBlank(message = "body is required") String body,
        String type,
        @Email(groups = SendNotificationRequest.EmailChecks.class,
                message = "email must be a valid email address")
        @Size(max = 500, groups = SendNotificationRequest.EmailChecks.class,
                message = "email must be at most 500 characters") String email,
        Map<String, String> data) {

    /** email rong/chi khoang trang = khong gui email (giu hanh vi cu); co gia tri thi bo khoang trang 2 dau. */
    public SendNotificationRequest {
        email = email == null || email.isBlank() ? null : email.strip();
    }

    /** Nhom validation rieng cho email — kiem tay o controller, loi thi chi bo kenh email. */
    public interface EmailChecks {
    }
}
