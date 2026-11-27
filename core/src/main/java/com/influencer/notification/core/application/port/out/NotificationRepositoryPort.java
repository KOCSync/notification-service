package com.influencer.notification.core.application.port.out;

import com.influencer.notification.core.domain.model.Notification;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence notifications. */
public interface NotificationRepositoryPort {

    Notification save(Notification notification);

    Optional<Notification> findByIdAndUserId(UUID id, UUID userId);

    List<Notification> findByUserId(UUID userId, int offset, int limit);

    long countByUserId(UUID userId);

    long countUnreadByUserId(UUID userId);
}
