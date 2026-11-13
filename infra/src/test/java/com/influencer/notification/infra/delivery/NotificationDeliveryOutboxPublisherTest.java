package com.influencer.notification.infra.delivery;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.notification.core.application.port.out.DeliveryOutcome;
import com.influencer.notification.core.application.port.out.EmailGatewayPort;
import com.influencer.notification.core.application.port.out.EmailNotSentException;
import com.influencer.notification.core.application.port.out.PushGatewayPort;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import com.influencer.notification.infra.persistence.adapter.NotificationDeliveryOutboxStore;
import com.influencer.notification.infra.persistence.entity.NotificationDeliveryOutboxJpaEntity;
import com.influencer.notification.infra.persistence.entity.NotificationJpaEntity;
import com.influencer.notification.infra.persistence.repository.NotificationJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationDeliveryOutboxPublisherTest {

    private static final Instant NOW = Instant.parse("2026-11-05T08:00:00Z");

    private final NotificationDeliveryOutboxStore store = mock(NotificationDeliveryOutboxStore.class);
    private final NotificationJpaRepository notifications = mock(NotificationJpaRepository.class);
    private final PushGatewayPort push = mock(PushGatewayPort.class);
    private final EmailGatewayPort email = mock(EmailGatewayPort.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final NotificationDeliveryOutboxProperties properties =
            new NotificationDeliveryOutboxProperties(100, 5,
                    Duration.ofMinutes(2), Duration.ofDays(30));
    private final NotificationDeliveryOutboxPublisher publisher =
            new NotificationDeliveryOutboxPublisher(store, notifications, push, email,
                    properties, new ObjectMapper(), clock);

    private NotificationJpaEntity notification;

    @BeforeEach
    void setUpNotification() {
        notification = NotificationJpaEntity.from(Notification.create(UUID.randomUUID(),
                "Title", "Body", "TYPE", "{\"businessId\":\"b-1\"}", NOW));
        when(notifications.findById(notification.getId())).thenReturn(Optional.of(notification));
    }

    @Test
    void pushSuccess_markSentVaLuuProviderId() {
        NotificationDeliveryOutboxJpaEntity delivery = claimed(NotificationChannel.PUSH, "token-1");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(delivery));
        when(push.send(eq("token-1"), eq("Title"), eq("Body"), any(),
                eq(delivery.getDeliveryId())))
                .thenReturn(DeliveryOutcome.delivered("projects/demo/messages/1"));

        publisher.publishPending();

        verify(store).markTerminal(delivery.getDeliveryId(), "SENT",
                "projects/demo/messages/1", NOW);
    }

    @Test
    void emailDisabled_markSkipped() {
        NotificationDeliveryOutboxJpaEntity delivery = claimed(
                NotificationChannel.EMAIL, "owner@example.invalid");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(delivery));
        when(email.send(any(), eq(delivery.getDeliveryId())))
                .thenReturn(DeliveryOutcome.skipped());

        publisher.publishPending();

        verify(store).markTerminal(delivery.getDeliveryId(), "SKIPPED", null, NOW);
    }

    @Test
    void gatewayException_markUncertainKhongBaoGioPending() {
        NotificationDeliveryOutboxJpaEntity delivery = claimed(NotificationChannel.PUSH, "token-1");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(delivery));
        when(push.send(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FCM unavailable"));

        publisher.publishPending();

        verify(store).markUncertain(delivery.getDeliveryId(), "FCM unavailable", NOW);
        verify(store, times(0)).markFailure(any(), any(), any(), anyInt(), any());
    }

    @Test
    void notificationKhongTonTai_markFailureTruocGatewayKhongGoiGateway() {
        NotificationDeliveryOutboxJpaEntity delivery = claimed(NotificationChannel.PUSH, "token-1");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(delivery));
        when(notifications.findById(delivery.getNotificationId())).thenReturn(Optional.empty());

        publisher.publishPending();

        verify(store).markFailure(delivery.getDeliveryId(),
                "Notification not found: " + delivery.getNotificationId(),
                NOW.plusSeconds(1), 5, NOW);
        verifyNoInteractions(push);
    }

    @Test
    void motDeliveryLoi_khongChanDeliveryKeTiep() {
        NotificationDeliveryOutboxJpaEntity first = claimed(NotificationChannel.PUSH, "token-1");
        NotificationDeliveryOutboxJpaEntity second = claimed(NotificationChannel.PUSH, "token-2");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(first, second));
        when(push.send(eq("token-1"), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("first failed"));
        when(push.send(eq("token-2"), any(), any(), any(), any()))
                .thenReturn(DeliveryOutcome.delivered("provider-2"));

        publisher.publishPending();

        verify(store).markUncertain(first.getDeliveryId(), "first failed", NOW);
        verify(store).markTerminal(second.getDeliveryId(), "SENT", "provider-2", NOW);
    }

    @Test
    void crashSauProviderTruocSent_markUncertainKhongGuiLai() {
        NotificationDeliveryOutboxJpaEntity delivery = claimed(NotificationChannel.PUSH, "token-1");
        when(store.claim(anyInt(), anyInt(), any(), any()))
                .thenReturn(List.of(delivery), List.of());
        when(push.send(any(), any(), any(), any(), any()))
                .thenReturn(DeliveryOutcome.delivered("provider-1"));
        doThrow(new IllegalStateException("database commit failed"))
                .when(store).markTerminal(delivery.getDeliveryId(), "SENT", "provider-1", NOW);

        publisher.publishPending();
        publisher.publishPending();

        verify(push, times(1)).send(any(), any(), any(), any(), any());
        verify(store).markUncertain(delivery.getDeliveryId(),
                "database commit failed", NOW);
    }

    @Test
    void emailGatewayDeadline_markUncertainKhongGoiGatewayLanNua() {
        // Adapter hết deadline tổng ném IllegalStateException — publisher phải
        // UNCERTAIN (gateway đã gọi), giữ nguyên last_error để đối chiếu runbook,
        // và không bao giờ gọi gateway lần hai cho deliveryId này.
        NotificationDeliveryOutboxJpaEntity delivery = claimed(
                NotificationChannel.EMAIL, "owner@example.invalid");
        when(store.claim(anyInt(), anyInt(), any(), any()))
                .thenReturn(List.of(delivery), List.of());
        when(email.send(any(), eq(delivery.getDeliveryId())))
                .thenThrow(new IllegalStateException(
                        "Email send timed out after 30000ms — het deadline khong huy loi gui"));

        publisher.publishPending();
        publisher.publishPending();

        verify(store).markUncertain(eq(delivery.getDeliveryId()),
                contains("timed out after 30000ms"), eq(NOW));
        verify(email, times(1)).send(any(), eq(delivery.getDeliveryId()));
        verify(store, times(0)).markFailure(any(), any(), any(), anyInt(), any());
    }

    @Test
    void emailNotSent_markFailureRetryKhongUncertain() {
        // Test đi XUYÊN publisher thật (gateway mock ném exception) để bắt lỗi
        // wrapping: EmailNotSentException phải đi nguyên từ adapter đến đây.
        // Whitelist phải TRƯỚC cờ gatewayCalled (cờ đã true trước deliver()).
        NotificationDeliveryOutboxJpaEntity delivery = claimed(
                NotificationChannel.EMAIL, "owner@example.invalid");
        when(store.claim(anyInt(), anyInt(), any(), any())).thenReturn(List.of(delivery));
        when(email.send(any(), eq(delivery.getDeliveryId())))
                .thenThrow(new EmailNotSentException(
                        "Email send rejected — executor (4 threads) day, chua bat dau gui"));

        publisher.publishPending();

        verify(store).markFailure(eq(delivery.getDeliveryId()),
                contains("chua bat dau gui"), eq(NOW.plusSeconds(1)), eq(5), eq(NOW));
        verify(store, times(0)).markUncertain(any(), any(), any());
        verify(email, times(1)).send(any(), eq(delivery.getDeliveryId()));
    }

    @Test
    void sweepStaleDelivering_goiStoreVoiThoiGianHienTai() {
        publisher.sweepStaleDelivering();

        verify(store).sweepStaleDelivering(NOW);
    }

    @Test
    void cleanupDungRetention() {
        publisher.cleanupTerminal();

        verify(store).cleanupTerminalBefore(NOW.minus(Duration.ofDays(30)));
    }

    private NotificationDeliveryOutboxJpaEntity claimed(NotificationChannel channel,
                                                         String recipient) {
        NotificationDelivery delivery = NotificationDelivery.create(
                notification.getId(), channel, recipient, NOW);
        NotificationDeliveryOutboxJpaEntity entity =
                NotificationDeliveryOutboxJpaEntity.from(delivery);
        entity.markSending(NOW, NOW.plusSeconds(120));
        return entity;
    }
}
