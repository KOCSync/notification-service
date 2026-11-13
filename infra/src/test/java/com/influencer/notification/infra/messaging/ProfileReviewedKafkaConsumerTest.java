package com.influencer.notification.infra.messaging;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.application.service.NotificationService;
import com.influencer.notification.core.domain.model.DeviceToken;
import com.influencer.notification.infra.persistence.repository.ProfileReviewKafkaInboxJpaRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfileReviewedKafkaConsumerTest {

    private final SendNotificationUseCase sender = mock(SendNotificationUseCase.class);
    private final ProfileReviewKafkaInboxJpaRepository inbox =
            mock(ProfileReviewKafkaInboxJpaRepository.class);
    private final ProfileReviewedKafkaConsumer consumer =
            new ProfileReviewedKafkaConsumer(sender, inbox);

    @BeforeEach
    void claimNewEvent() {
        when(inbox.claimIfAbsent(any(UUID.class), anyString(), anyInt(), anyLong()))
                .thenReturn(1);
    }

    @Test
    void approved_goThongBaoDungTypeVaEmail() throws Exception {
        UUID businessId = UUID.randomUUID();
        String payload = payload(businessId, "APPROVED", UUID.randomUUID(), null);

        consumer.onEvent(record(businessId.toString(), payload));

        ArgumentCaptor<SendNotificationUseCase.SendCommand> captor =
                ArgumentCaptor.forClass(SendNotificationUseCase.SendCommand.class);
        verify(sender).send(captor.capture());
        SendNotificationUseCase.SendCommand sent = captor.getValue();
        assertThat(sent.type()).isEqualTo("BUSINESS_PROFILE_APPROVED");
        assertThat(sent.email()).isEqualTo("owner@example.com");
        assertThat(sent.title()).contains("đã được duyệt");
        assertThat(sent.data()).containsEntry("businessId", businessId.toString());
    }

    @Test
    void rejected_goThongBaoCoReason() throws Exception {
        UUID businessId = UUID.randomUUID();
        String payload = payload(businessId, "REJECTED", UUID.randomUUID(), "Thieu giay phep");

        consumer.onEvent(record(businessId.toString(), payload));

        ArgumentCaptor<SendNotificationUseCase.SendCommand> captor =
                ArgumentCaptor.forClass(SendNotificationUseCase.SendCommand.class);
        verify(sender).send(captor.capture());
        assertThat(captor.getValue().type()).isEqualTo("BUSINESS_PROFILE_REJECTED");
        assertThat(captor.getValue().body()).contains("Thieu giay phep");
    }

    @Test
    void ownerNull_claimInboxNhungKhongGui() throws Exception {
        UUID businessId = UUID.randomUUID();

        consumer.onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", null, null)));

        verify(inbox).claimIfAbsent(any(UUID.class), anyString(), anyInt(), anyLong());
        verify(sender, never()).send(any());
    }

    @Test
    void eventDaXuLy_dedupeKhongGuiLai() throws Exception {
        UUID businessId = UUID.randomUUID();
        when(inbox.claimIfAbsent(any(UUID.class), anyString(), anyInt(), anyLong()))
                .thenReturn(0);

        consumer.onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", UUID.randomUUID(), null)));

        verify(sender, never()).send(any());
    }

    @Test
    void senderLoi_lanRaDeTransactionRollbackInbox() {
        UUID businessId = UUID.randomUUID();
        when(sender.send(any())).thenThrow(new IllegalStateException("notification db down"));

        assertThatThrownBy(() -> consumer.onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", UUID.randomUUID(), null))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("notification db down");
    }

    @Test
    void crashTruocCommit_redeliveryChiQueueLaiKhongTheGoiExternalGateway()
            throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID businessId = UUID.randomUUID();
        String payload = payload(businessId, "APPROVED", ownerId, null);
        ConsumerRecord<String, String> event = record(businessId.toString(), payload);

        NotificationRepositoryPort notifications = mock(NotificationRepositoryPort.class);
        DeviceTokenRepositoryPort deviceTokens = mock(DeviceTokenRepositoryPort.class);
        NotificationDeliveryOutboxPort deliveryOutbox = mock(NotificationDeliveryOutboxPort.class);
        ProfileReviewKafkaInboxJpaRepository crashInbox =
                mock(ProfileReviewKafkaInboxJpaRepository.class);
        Clock clock = Clock.fixed(Instant.parse("2026-11-05T00:00:00Z"), ZoneOffset.UTC);

        when(notifications.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(deviceTokens.findAllByUserId(ownerId)).thenReturn(List.of(
                DeviceToken.create(ownerId, "fake-fcm-token", "ANDROID", clock.instant())));
        // The first transaction's inbox claim is modelled as rolled back, so redelivery claims again.
        when(crashInbox.claimIfAbsent(any(UUID.class), anyString(), anyInt(), anyLong()))
                .thenReturn(1, 1);

        NotificationService realSender = new NotificationService(
                notifications, deviceTokens, deliveryOutbox, clock);
        ProfileReviewedKafkaConsumer crashConsumer =
                new ProfileReviewedKafkaConsumer(realSender, crashInbox);

        assertThatThrownBy(() -> consumeThenCrashBeforeCommit(crashConsumer, event))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("simulated crash after enqueue, before commit");
        crashConsumer.onEvent(event);

        verify(deliveryOutbox, org.mockito.Mockito.times(2)).enqueueAll(any());
    }

    @Test
    void decisionLa_ngoai_QuaDltTruocKhiClaimInbox() {
        UUID businessId = UUID.randomUUID();

        assertThatThrownBy(() -> consumer.onEvent(record(businessId.toString(),
                payload(businessId, "MAYBE", UUID.randomUUID(), null))))
                .isInstanceOf(IllegalArgumentException.class);
        verify(inbox, never()).claimIfAbsent(any(), anyString(), anyInt(), anyLong());
        verify(sender, never()).send(any());
    }

    @Test
    void jsonLoi_retryRoiQuaDlt() {
        assertThatThrownBy(() -> consumer.onEvent(record("key", "khong-phai-json")))
                .isInstanceOf(Exception.class);
        verify(inbox, never()).claimIfAbsent(any(), anyString(), anyInt(), anyLong());
        verify(sender, never()).send(any());
    }

    private String payload(UUID businessId, String decision, UUID ownerUserId, String reason) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"businessId\":\"" + businessId
                + "\",\"decision\":\"" + decision + "\",\"companyName\":\"Cong ty ABC\""
                + ",\"ownerUserId\":" + (ownerUserId == null ? "null" : "\"" + ownerUserId + "\"")
                + ",\"ownerEmail\":\"owner@example.com\""
                + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(ProfileReviewedKafkaConsumer.TOPIC, 0, 0, key, value);
    }

    private void consumeThenCrashBeforeCommit(ProfileReviewedKafkaConsumer target,
                                              ConsumerRecord<String, String> event)
            throws Exception {
        target.onEvent(event);
        throw new IllegalStateException("simulated crash after enqueue, before commit");
    }
}
