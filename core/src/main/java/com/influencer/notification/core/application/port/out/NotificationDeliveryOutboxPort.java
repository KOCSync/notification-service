package com.influencer.notification.core.application.port.out;

import com.influencer.notification.core.domain.model.NotificationDelivery;

import java.util.List;

public interface NotificationDeliveryOutboxPort {

    void enqueueAll(List<NotificationDelivery> deliveries);
}
