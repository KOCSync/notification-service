package com.influencer.notification.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Device token FCM cua 1 user — 1 user co nhieu device.
 * Khong annotation JPA/Lombok — persistence adapter (infra) giua entity rieng.
 */
public class DeviceToken {

    private final UUID id;
    private final UUID userId;
    private final String token;
    private final String platform;
    private final Instant createdAt;
    private final Instant updatedAt;

    private DeviceToken(UUID id, UUID userId, String token, String platform,
                        Instant createdAt, Instant updatedAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.token = Objects.requireNonNull(token, "token");
        this.platform = Objects.requireNonNull(platform, "platform");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public static DeviceToken create(UUID userId, String token, String platform, Instant now) {
        Objects.requireNonNull(now, "now");
        return new DeviceToken(UUID.randomUUID(), userId, token, platform, now, now);
    }

    public static DeviceToken restore(UUID id, UUID userId, String token, String platform,
                                      Instant createdAt, Instant updatedAt) {
        return new DeviceToken(id, userId, token, platform, createdAt, updatedAt);
    }

    public UUID getId() {
        return id;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
