package com.influencer.notification.api.web.dto;

import com.influencer.notification.core.domain.model.DeviceToken;

import java.time.Instant;
import java.util.UUID;

public record DeviceResponse(UUID id, String token, String platform, Instant createdAt) {

    public static DeviceResponse from(DeviceToken deviceToken) {
        return new DeviceResponse(deviceToken.getId(), deviceToken.getToken(),
                deviceToken.getPlatform(), deviceToken.getCreatedAt());
    }
}
