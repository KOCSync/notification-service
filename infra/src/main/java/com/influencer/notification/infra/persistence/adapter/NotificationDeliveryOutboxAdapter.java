package com.influencer.notification.infra.persistence.adapter;

import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import com.influencer.notification.infra.persistence.entity.NotificationDeliveryOutboxJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationDeliveryOutboxJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class NotificationDeliveryOutboxAdapter implements NotificationDeliveryOutboxPort {

    private final NotificationDeliveryOutboxJpaRepository repository;

    public NotificationDeliveryOutboxAdapter(NotificationDeliveryOutboxJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void enqueueAll(List<NotificationDelivery> deliveries) {
        repository.saveAll(deliveries.stream()
                .map(NotificationDeliveryOutboxJpaEntity::from)
                .toList());
    }
}
