package com.influencer.notification.core.application.port.out;

import com.influencer.notification.core.domain.model.DeviceToken;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistence device_tokens. */
public interface DeviceTokenRepositoryPort {

    DeviceToken save(DeviceToken deviceToken);

    Optional<DeviceToken> findByToken(String token);

    List<DeviceToken> findAllByUserId(UUID userId);

    void deleteByToken(String token);
}
