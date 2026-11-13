package com.influencer.notification.infra.persistence.entity;

import com.influencer.notification.core.domain.model.Notification;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** JPA entity cho bang `notifications` (lich su thong bao, append + mark read). */
@Entity
@Table(name = "notifications")
public class NotificationJpaEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @Column(name = "type", length = 50)
    private String type;

    /** JSON tuy chon {kocId, businessId...} — core khong dung Jackson. */
    @Column(name = "data", columnDefinition = "text")
    private String data;

    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected NotificationJpaEntity() {
    }

    public static NotificationJpaEntity from(Notification notification) {
        NotificationJpaEntity entity = new NotificationJpaEntity();
        entity.id = notification.getId();
        entity.userId = notification.getUserId();
        entity.title = notification.getTitle();
        entity.body = notification.getBody();
        entity.type = notification.getType();
        entity.data = notification.getData();
        entity.read = notification.isRead();
        entity.createdAt = toLocal(notification.getCreatedAt());
        return entity;
    }

    public Notification toDomain() {
        return Notification.restore(id, userId, title, body, type, data, read,
                createdAt.toInstant(ZoneOffset.UTC));
    }

    /** Cap nhat trang thai doc (id/user/createdAt giu nguyen). */
    public void apply(Notification notification) {
        this.read = notification.isRead();
    }

    private static LocalDateTime toLocal(java.time.Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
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

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
