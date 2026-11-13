package com.influencer.notification.core.application.port.in;

import java.util.Map;
import java.util.UUID;

/** Luu notification va queue FCM/email vao durable delivery outbox. */
public interface SendNotificationUseCase {

    /**
     * Command tu internal API (cac service khac goi).
     *
     * @param email dia chi email ben nhan (TUY CHON). Co email thi tao mot
     *              delivery outbox row; khong co thi chi queue cac FCM token.
     */
    SendResult send(SendCommand command);

    /** Overload cu (khong email) de controller/test cu khong phai doi. */
    default SendResult send(UUID userId, String title, String body, String type,
                            Map<String, String> data) {
        return send(new SendCommand(userId, title, body, type, data, null));
    }

    /**
     * @param sent  so token push thanh cong
     * @param failed so token loi (token het han / khong hop le — khong
     *               xoa token o day, FCM self-heal khi app unregister)
     */
    record SendResult(int sent, int failed, UUID notificationId, int queued, String status) {
    }

    record SendCommand(UUID userId, String title, String body, String type,
                       Map<String, String> data, String email) {
    }
}
