package com.influencer.notification.infra.persistence.entity;

import com.influencer.notification.core.domain.model.NotificationDelivery;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "notification_delivery_outbox",
        uniqueConstraints = @UniqueConstraint(name = "uk_notification_delivery_target",
                columnNames = {"notification_id", "channel", "recipient"}))
public class NotificationDeliveryOutboxJpaEntity {

    @Id
    @Column(name = "delivery_id", nullable = false)
    private UUID deliveryId;

    @Column(name = "notification_id", nullable = false)
    private UUID notificationId;

    @Column(nullable = false, length = 16)
    private String channel;

    @Column(nullable = false, length = 500)
    private String recipient;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "lease_until")
    private LocalDateTime leaseUntil;

    @Column(name = "provider_message_id", length = 500)
    private String providerMessageId;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    protected NotificationDeliveryOutboxJpaEntity() {
    }

    public static NotificationDeliveryOutboxJpaEntity from(NotificationDelivery delivery) {
        NotificationDeliveryOutboxJpaEntity entity = new NotificationDeliveryOutboxJpaEntity();
        entity.deliveryId = delivery.deliveryId();
        entity.notificationId = delivery.notificationId();
        entity.channel = delivery.channel().name();
        entity.recipient = delivery.recipient();
        entity.status = "PENDING";
        entity.attempts = 0;
        entity.nextAttemptAt = toLocal(delivery.createdAt());
        entity.createdAt = toLocal(delivery.createdAt());
        entity.updatedAt = toLocal(delivery.createdAt());
        return entity;
    }

    public void markSending(Instant now, Instant leaseUntil) {
        status = "SENDING";
        attempts++;
        this.leaseUntil = toLocal(leaseUntil);
        updatedAt = toLocal(now);
        lastError = null;
    }

    public void markTerminal(String terminalStatus, String providerMessageId, Instant now) {
        status = terminalStatus;
        this.providerMessageId = providerMessageId;
        sentAt = toLocal(now);
        updatedAt = toLocal(now);
        leaseUntil = null;
        lastError = null;
    }

    public void markFailure(String error, Instant nextAttemptAt, int maxAttempts, Instant now) {
        status = attempts >= maxAttempts ? "FAILED" : "PENDING";
        this.nextAttemptAt = toLocal(nextAttemptAt);
        updatedAt = toLocal(now);
        leaseUntil = null;
        lastError = truncate(error, 1000);
    }

    /**
     * UNCERTAIN: gateway da duoc goi nhung ket qua khong xac dinh
     * (exception sau khi goi, hoac lease het han truoc khi biet ket qua).
     * Khong bao gio retry — tranh gui trung; chap nhan co the mat mot lan gui.
     */
    public void markUncertain(String error, Instant now) {
        status = "UNCERTAIN";
        updatedAt = toLocal(now);
        leaseUntil = null;
        lastError = truncate(error, 1000);
    }

    public void markExpiredLeaseFailed(Instant now) {
        status = "FAILED";
        leaseUntil = null;
        updatedAt = toLocal(now);
        lastError = "Delivery lease expired after maximum attempts";
    }

    public UUID getDeliveryId() {
        return deliveryId;
    }

    public UUID getNotificationId() {
        return notificationId;
    }

    public String getChannel() {
        return channel;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public String getLeaseUntil() {
        return leaseUntil == null ? null : leaseUntil.toString();
    }

    private static LocalDateTime toLocal(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
