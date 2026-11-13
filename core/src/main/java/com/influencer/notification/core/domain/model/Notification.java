package com.influencer.notification.core.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Lich su thong bao gui den user — luu truoc khi push FCM (ke ca khi
 * user chua co device -> doc duoc tren app).
 */
public class Notification {

    private final UUID id;
    private final UUID userId;
    private final String title;
    private final String body;
    private final String type;
    private final String data;
    private boolean read;
    private final Instant createdAt;

    private Notification(UUID id, UUID userId, String title, String body, String type,
                         String data, boolean read, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.title = Objects.requireNonNull(title, "title");
        this.body = Objects.requireNonNull(body, "body");
        this.type = type;
        this.data = data;
        this.read = read;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public static Notification create(UUID userId, String title, String body, String type,
                                      String data, Instant now) {
        Objects.requireNonNull(now, "now");
        return new Notification(UUID.randomUUID(), userId, title, body, type, data, false, now);
    }

    public static Notification restore(UUID id, UUID userId, String title, String body,
                                       String type, String data, boolean read, Instant createdAt) {
        return new Notification(id, userId, title, body, type, data, read, createdAt);
    }

    public void markRead() {
        this.read = true;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getBody() {
        return body;
    }

    public String getType() {
        return type;
    }

    public String getData() {
        return data;
    }

    public boolean isRead() {
        return read;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
