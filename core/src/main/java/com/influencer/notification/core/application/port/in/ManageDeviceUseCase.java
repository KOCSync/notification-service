package com.influencer.notification.core.application.port.in;

import com.influencer.notification.core.domain.model.DeviceToken;

import java.time.Clock;
import java.util.UUID;

/** Quan ly device token FCM (dang ky / huy) — userId lay tu JWT. */
public interface ManageDeviceUseCase {

    /**
     * Dang ky device token cho user. Token da co (cung user) -> cap nhat
     * platform; token thuoc user khac -> DuplicateDeviceTokenException.
     */
    DeviceToken register(UUID userId, String token, String platform);

    /**
     * Huy token — chi xoa duoc token thuoc user goi; khong tim thay / khong
     * thuoc user -> NotificationNotFoundException.
     */
    void unregister(UUID userId, String token);
}
