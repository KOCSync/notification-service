package com.influencer.notification.api.web.dto;

import com.influencer.notification.core.application.port.in.GetNotificationQuery;

import java.util.List;

public record NotificationPageResponse(List<NotificationResponse> content,
                                       long totalElements, int page, int size) {

    public static NotificationPageResponse from(GetNotificationQuery.NotificationPage page) {
        return new NotificationPageResponse(
                page.content().stream().map(NotificationResponse::from).toList(),
                page.totalElements(), page.page(), page.size());
    }
}
