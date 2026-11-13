package com.influencer.notification.core.application.port.out;

import java.util.UUID;

/**
 * Outbound port: gửi email. Adapter implement bằng SMTP (Gmail).
 * Khi cấu hình email tắt, adapter phải là no-op — khong để port bỏ trống
 * để wiring + test luôn chạy được.
 */
public interface EmailGatewayPort {

    DeliveryOutcome send(EmailRequest request, UUID deliveryId);
}
