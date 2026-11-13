package com.influencer.notification.infra.delivery;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.notification.core.application.port.out.DeliveryOutcome;
import com.influencer.notification.core.application.port.out.EmailGatewayPort;
import com.influencer.notification.core.application.port.out.EmailNotSentException;
import com.influencer.notification.core.application.port.out.EmailRequest;
import com.influencer.notification.core.application.port.out.PushGatewayPort;
import com.influencer.notification.infra.persistence.adapter.NotificationDeliveryOutboxStore;
import com.influencer.notification.infra.persistence.entity.NotificationJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationJpaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

@Component
public class NotificationDeliveryOutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeliveryOutboxPublisher.class);
    private static final Duration[] BACKOFF = {
            Duration.ofSeconds(1),
            Duration.ofSeconds(5),
            Duration.ofSeconds(30),
            Duration.ofMinutes(5),
            Duration.ofMinutes(30)
    };

    private final NotificationDeliveryOutboxStore store;
    private final NotificationJpaRepository notifications;
    private final PushGatewayPort pushGateway;
    private final EmailGatewayPort emailGateway;
    private final NotificationDeliveryOutboxProperties properties;
    private final ObjectMapper mapper;
    private final Clock clock;

    public NotificationDeliveryOutboxPublisher(NotificationDeliveryOutboxStore store,
                                               NotificationJpaRepository notifications,
                                               PushGatewayPort pushGateway,
                                               EmailGatewayPort emailGateway,
                                               NotificationDeliveryOutboxProperties properties,
                                               ObjectMapper mapper,
                                               Clock clock) {
        this.store = store;
        this.notifications = notifications;
        this.pushGateway = pushGateway;
        this.emailGateway = emailGateway;
        this.properties = properties;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.delivery-outbox.publish-delay-ms:1000}")
    public void publishPending() {
        Instant now = clock.instant();
        for (var delivery : store.claim(properties.batchSize(), properties.maxAttempts(),
                properties.lease(), now)) {
            // Cờ đánh dấu đã gọi gateway. Đặt true ngay trước deliver():
            // mọi exception SAU điểm này (kể cả map kết quả, markTerminal) có thể
            // đã gửi thành công -> UNCERTAIN, không bao giờ PENDING để gửi lại.
            // Đánh đổi: exception xảy ra ngay bên trong deliver() trước khi gửi
            // thật (ví dụ resolve token) cũng thành UNCERTAIN — mất một lần gửi
            // để đổi lấy việc không bao giờ gửi trùng.
            boolean gatewayCalled = false;
            try {
                NotificationJpaEntity notification = notifications
                        .findById(delivery.getNotificationId())
                        .orElseThrow(() -> new IllegalStateException(
                                "Notification not found: " + delivery.getNotificationId()));
                gatewayCalled = true;
                DeliveryOutcome outcome = deliver(delivery.getChannel(), delivery.getRecipient(),
                        delivery.getDeliveryId(), notification);
                String terminal = outcome.status() == DeliveryOutcome.Status.SKIPPED
                        ? "SKIPPED" : "SENT";
                store.markTerminal(delivery.getDeliveryId(), terminal,
                        outcome.providerMessageId(), clock.instant());
            } catch (Exception failure) {
                Instant failedAt = clock.instant();
                if (failure instanceof EmailNotSentException) {
                    // Whitelist TRƯỚC cờ gatewayCalled: cờ đã true từ trước khi
                    // gọi deliver(), kiểm tra cờ trước sẽ đẩy rejection vào nhầm
                    // UNCERTAIN. Rejection xảy ra đồng bộ trước khi thread nào
                    // nhặt task — chắc chắn CHƯA gửi, retry an toàn (không trùng).
                    store.markFailure(delivery.getDeliveryId(), failure.getMessage(),
                            failedAt.plus(backoffFor(delivery.getAttempts())),
                            properties.maxAttempts(), failedAt);
                    log.warn("Notification delivery {} attempt {} REJECTED (executor busy, "
                                    + "not sent) — retry with backoff",
                            delivery.getDeliveryId(), delivery.getAttempts());
                } else if (gatewayCalled) {
                    store.markUncertain(delivery.getDeliveryId(), failure.getMessage(), failedAt);
                    log.warn("Notification delivery {} attempt {} UNCERTAIN — "
                                    + "gateway already called, not retrying",
                            delivery.getDeliveryId(), delivery.getAttempts(), failure);
                } else {
                    store.markFailure(delivery.getDeliveryId(), failure.getMessage(),
                            failedAt.plus(backoffFor(delivery.getAttempts())),
                            properties.maxAttempts(), failedAt);
                    log.warn("Notification delivery {} attempt {} failed before gateway",
                            delivery.getDeliveryId(), delivery.getAttempts(), failure);
                }
            }
        }
    }

    @Scheduled(fixedDelayString = "${app.delivery-outbox.sweep-delay-ms:30000}")
    public void sweepStaleDelivering() {
        int swept = store.sweepStaleDelivering(clock.instant());
        if (swept > 0) {
            log.warn("Swept {} stale SENDING delivery rows to UNCERTAIN", swept);
        }
    }

    @Scheduled(fixedDelayString = "${app.delivery-outbox.cleanup-delay-ms:3600000}")
    public void cleanupTerminal() {
        int deleted = store.cleanupTerminalBefore(clock.instant().minus(properties.retention()));
        if (deleted > 0) {
            log.info("Deleted {} terminal notification delivery rows", deleted);
        }
    }

    private DeliveryOutcome deliver(String channel, String recipient,
                                    java.util.UUID deliveryId,
                                    NotificationJpaEntity notification) throws Exception {
        return switch (channel) {
            case "PUSH" -> pushGateway.send(recipient, notification.getTitle(),
                    notification.getBody(), readData(notification.getData()), deliveryId);
            case "EMAIL" -> emailGateway.send(new EmailRequest(recipient,
                    notification.getTitle(), notification.getBody(), false), deliveryId);
            default -> throw new IllegalArgumentException("Unknown delivery channel: " + channel);
        };
    }

    private Map<String, String> readData(String json) throws Exception {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        return mapper.readValue(json, new TypeReference<>() { });
    }

    private static Duration backoffFor(int attempts) {
        int index = Math.max(0, Math.min(attempts - 1, BACKOFF.length - 1));
        return BACKOFF[index];
    }
}
