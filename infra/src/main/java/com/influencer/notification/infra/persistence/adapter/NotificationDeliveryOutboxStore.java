package com.influencer.notification.infra.persistence.adapter;

import com.influencer.notification.infra.persistence.entity.NotificationDeliveryOutboxJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationDeliveryOutboxJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
public class NotificationDeliveryOutboxStore {

    private final NotificationDeliveryOutboxJpaRepository repository;

    public NotificationDeliveryOutboxStore(NotificationDeliveryOutboxJpaRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<NotificationDeliveryOutboxJpaEntity> claim(int batchSize, int maxAttempts,
                                                            Duration lease, Instant now) {
        List<NotificationDeliveryOutboxJpaEntity> claimed = new ArrayList<>();
        for (NotificationDeliveryOutboxJpaEntity delivery : repository.claimAvailable(
                LocalDateTime.ofInstant(now, ZoneOffset.UTC), batchSize)) {
            if (delivery.getAttempts() >= maxAttempts) {
                delivery.markExpiredLeaseFailed(now);
                continue;
            }
            delivery.markSending(now, now.plus(lease));
            claimed.add(delivery);
        }
        repository.flush();
        return List.copyOf(claimed);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markTerminal(UUID deliveryId, String status,
                             String providerMessageId, Instant now) {
        NotificationDeliveryOutboxJpaEntity delivery = repository.findById(deliveryId)
                .orElseThrow(() -> new IllegalStateException("Delivery not found: " + deliveryId));
        delivery.markTerminal(status, providerMessageId, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailure(UUID deliveryId, String error, Instant nextAttemptAt,
                            int maxAttempts, Instant now) {
        NotificationDeliveryOutboxJpaEntity delivery = repository.findById(deliveryId)
                .orElseThrow(() -> new IllegalStateException("Delivery not found: " + deliveryId));
        delivery.markFailure(error, nextAttemptAt, maxAttempts, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markUncertain(UUID deliveryId, String error, Instant now) {
        NotificationDeliveryOutboxJpaEntity delivery = repository.findById(deliveryId)
                .orElseThrow(() -> new IllegalStateException("Delivery not found: " + deliveryId));
        delivery.markUncertain(error, now);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int sweepStaleDelivering(Instant now) {
        return repository.sweepStaleDelivering(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int cleanupTerminalBefore(Instant cutoff) {
        return repository.deleteTerminalBefore(LocalDateTime.ofInstant(cutoff, ZoneOffset.UTC));
    }
}
