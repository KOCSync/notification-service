package com.influencer.notification.core.application.port.out;

/**
 * Yêu cầu gửi email 1 bên nhận. Plain text là chuẩn mặc định ({@code html=false});
 * nếu bật HTML thì nội dung do caller dựng và receiver phải tự escape
 * (lý do từ chối do Admin nhập tối đa 500 ký tự — không HTML-encode tự động).
 */
public record EmailRequest(String to, String subject, String body, boolean html) {
}
