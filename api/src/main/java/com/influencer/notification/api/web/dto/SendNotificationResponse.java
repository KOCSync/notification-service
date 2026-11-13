package com.influencer.notification.api.web.dto;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;

import java.util.UUID;

public record SendNotificationResponse(int sent, int failed, UUID notificationId,
                                       int queued, String status) {

    public static SendNotificationResponse from(SendNotificationUseCase.SendResult result) {
        return new SendNotificationResponse(result.sent(), result.failed(), result.notificationId(),
                result.queued(), result.status());
    }
}
