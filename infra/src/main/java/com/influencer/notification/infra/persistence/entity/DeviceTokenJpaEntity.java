package com.influencer.notification.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * JPA entity cho bang `device_tokens` (ddl-auto update tao trong
 * notification_db). Token FCM unique — 1 token chi thuoc 1 user.
 */
@Entity
@Table(name = "device_tokens",
        uniqueConstraints = @UniqueConstraint(name = "uk_device_tokens_token", columnNames = "token"))
public class DeviceTokenJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "token", nullable = false, length = 500)
    private String token;

    @Column(name = "platform", nullable = false, length = 10)
    private String platform;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected DeviceTokenJpaEntity() {
    }

    public static DeviceTokenJpaEntity from(com.influencer.notification.core.domain.model.DeviceToken deviceToken) {
        DeviceTokenJpaEntity entity = new DeviceTokenJpaEntity();
        entity.id = deviceToken.getId();
        entity.userId = deviceToken.getUserId();
        entity.token = deviceToken.getToken();
        entity.platform = deviceToken.getPlatform();
        entity.createdAt = toLocal(deviceToken.getCreatedAt());
        entity.updatedAt = toLocal(deviceToken.getUpdatedAt());
        return entity;
    }

    public com.influencer.notification.core.domain.model.DeviceToken toDomain() {
        return com.influencer.notification.core.domain.model.DeviceToken.restore(
                id, userId, token, platform,
                createdAt.toInstant(ZoneOffset.UTC), updatedAt.toInstant(ZoneOffset.UTC));
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getToken() {
        return token;
    }

    public String getPlatform() {
        return platform;
    }

    public void setPlatform(String platform) {
        this.platform = platform;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
