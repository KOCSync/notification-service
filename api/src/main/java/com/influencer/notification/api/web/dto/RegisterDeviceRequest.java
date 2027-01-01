package com.influencer.notification.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/v1/devices — dang ky FCM token (userId lay tu JWT). */
public record RegisterDeviceRequest(
        @NotBlank(message = "token is required")
        @Size(max = 500, message = "token must be at most 500 characters") String token,
        String platform) {
}
