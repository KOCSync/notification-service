package com.influencer.notification.api.web.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/v1/devices — dang ky FCM token (userId lay tu JWT). */
public record RegisterDeviceRequest(
        @NotBlank(message = "token is required") String token,
        String platform) {
}
