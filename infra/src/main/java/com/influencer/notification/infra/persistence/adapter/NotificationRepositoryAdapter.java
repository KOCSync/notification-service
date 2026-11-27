package com.influencer.notification.infra.persistence.adapter;

import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.infra.persistence.entity.NotificationJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationJpaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * save() co logic existsById + findById + save — phai la 1 transaction chung
 * (khac truoc day: moi JPA call la 1 tx ngam rieng, khong dam bao atomicity).
 * Transactional send facade bao notification va delivery outbox cung commit/rollback.
 */
@Component
@Transactional
public class NotificationRepositoryAdapter implements NotificationRepositoryPort {

    private final NotificationJpaRepository repository;

    public NotificationRepositoryAdapter(NotificationJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public Notification save(Notification notification) {
        NotificationJpaEntity entity = NotificationJpaEntity.from(notification);
        if (repository.existsById(notification.getId())) {
            NotificationJpaEntity managed = repository.findById(notification.getId()).orElseThrow();
            managed.apply(notification);
            return repository.save(managed).toDomain();
        }
        return repository.save(entity).toDomain();
    }

    @Override
    public Optional<Notification> findByIdAndUserId(UUID id, UUID userId) {
        return repository.findByIdAndUserId(id, userId).map(NotificationJpaEntity::toDomain);
    }

    @Override
    public List<Notification> findByUserId(UUID userId, int offset, int limit) {
        int page = limit <= 0 ? 0 : offset / limit;
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page, limit))
                .map(NotificationJpaEntity::toDomain)
                .getContent();
    }

    @Override
    public long countByUserId(UUID userId) {
        return repository.findByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 1)).getTotalElements();
    }

    @Override
    public long countUnreadByUserId(UUID userId) {
        return repository.countByUserIdAndIsReadFalse(userId);
    }
}
