package com.influencer.notification.infra.persistence.adapter;

import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.domain.model.DeviceToken;
import com.influencer.notification.infra.persistence.entity.DeviceTokenJpaEntity;
import com.influencer.notification.infra.persistence.repository.DeviceTokenJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@Transactional
public class DeviceTokenRepositoryAdapter implements DeviceTokenRepositoryPort {

    private final DeviceTokenJpaRepository repository;

    public DeviceTokenRepositoryAdapter(DeviceTokenJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public DeviceToken save(DeviceToken deviceToken) {
        DeviceTokenJpaEntity entity = DeviceTokenJpaEntity.from(deviceToken);
        return repository.save(entity).toDomain();
    }

    @Override
    public Optional<DeviceToken> findByToken(String token) {
        return repository.findByToken(token).map(DeviceTokenJpaEntity::toDomain);
    }

    @Override
    public List<DeviceToken> findAllByUserId(UUID userId) {
        return repository.findAll().stream()
                .filter(entity -> entity.getUserId().equals(userId))
                .map(DeviceTokenJpaEntity::toDomain)
                .toList();
    }

    @Override
    public void deleteByToken(String token) {
        repository.findByToken(token).ifPresent(repository::delete);
    }
}
