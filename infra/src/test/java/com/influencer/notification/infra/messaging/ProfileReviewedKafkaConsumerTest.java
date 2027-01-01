package com.influencer.notification.infra.messaging;

import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.application.service.NotificationService;
import com.influencer.notification.core.domain.model.DeviceToken;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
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
    void jsonLoi_quaThangDltKhongRetry() {
        assertThatThrownBy(() -> consumer.onEvent(record("key", "khong-phai-json")))
                .isExactlyInstanceOf(IllegalArgumentException.class);
        verify(inbox, never()).claimIfAbsent(any(), anyString(), anyInt(), anyLong());
        verify(sender, never()).send(any());
    }

    // ===== ownerEmail sai -> bo kenh email, van luu in-app (cung luat REST) =====

    private record RealPipe(ProfileReviewedKafkaConsumer consumer, NotificationRepositoryPort notifications,
                            NotificationDeliveryOutboxPort outbox) {
    }

    private RealPipe realPipe(UUID ownerId, boolean withDevice) {
        NotificationRepositoryPort notifications = mock(NotificationRepositoryPort.class);
        DeviceTokenRepositoryPort deviceTokens = mock(DeviceTokenRepositoryPort.class);
        NotificationDeliveryOutboxPort outbox = mock(NotificationDeliveryOutboxPort.class);
        Clock clock = Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC);
        when(notifications.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(deviceTokens.findAllByUserId(ownerId)).thenReturn(withDevice
                ? List.of(DeviceToken.create(ownerId, "fake-fcm-token", "ANDROID", clock.instant()))
                : List.of());
        NotificationService real = new NotificationService(notifications, deviceTokens, outbox, clock);
        return new RealPipe(new ProfileReviewedKafkaConsumer(real, inbox), notifications, outbox);
    }

    @SuppressWarnings("unchecked")
    private static List<NotificationDelivery> enqueued(NotificationDeliveryOutboxPort outbox) {
        ArgumentCaptor<List<NotificationDelivery>> captor = ArgumentCaptor.forClass(List.class);
        verify(outbox).enqueueAll(captor.capture());
        return captor.getValue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"not-an-email", "a@@example.test",
            "koc@example..test", "a b@example.test"})
    void ownerEmailSaiDinhDang_vanLuuInApp_khongQueueEmail(String email) throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID businessId = UUID.randomUUID();
        RealPipe pipe = realPipe(ownerId, false);

        pipe.consumer().onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", ownerId, null, "\"" + email + "\"")));

        verify(pipe.notifications()).save(any());
        verify(pipe.outbox(), never()).enqueueAll(any());
    }

    @Test
    void ownerEmailQua500KyTu_vanLuuInApp_chiQueuePush() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID businessId = UUID.randomUUID();
        RealPipe pipe = realPipe(ownerId, true);
        String longEmail = "a".repeat(488) + "@example.test"; // 501 ký tự

        pipe.consumer().onEvent(record(businessId.toString(),
                payload(businessId, "REJECTED", ownerId, "Thieu giay phep", "\"" + longEmail + "\"")));

        verify(pipe.notifications()).save(any());
        assertThat(enqueued(pipe.outbox())).singleElement()
                .satisfies(d -> assertThat(d.channel()).isEqualTo(NotificationChannel.PUSH));
    }

    @Test
    void ownerEmailHopLe_coKhoangTrang_stripRoiQueueEmail() throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID businessId = UUID.randomUUID();
        RealPipe pipe = realPipe(ownerId, false);

        pipe.consumer().onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", ownerId, null, "\"  owner@example.test \"")));

        assertThat(enqueued(pipe.outbox())).singleElement().satisfies(d -> {
            assertThat(d.channel()).isEqualTo(NotificationChannel.EMAIL);
            assertThat(d.recipient()).isEqualTo("owner@example.test");
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"null", "\"\"", "\"   \"", "123"})
    void ownerEmailTrongHoacLaSo_khongVo(String emailJson) throws Exception {
        UUID ownerId = UUID.randomUUID();
        UUID businessId = UUID.randomUUID();
        RealPipe pipe = realPipe(ownerId, false);

        pipe.consumer().onEvent(record(businessId.toString(),
                payload(businessId, "APPROVED", ownerId, null, emailJson)));

        verify(pipe.notifications()).save(any());
        verify(pipe.outbox(), never()).enqueueAll(any());
    }

    // ===== message exception khong lo payload / ownerEmail =====

    private static final String PII_EMAIL_FIXTURE = "secret.owner@example.test";

    @Test
    void rejectedKhongReason_messageKhongChuaPayload() {
        UUID businessId = UUID.randomUUID();
        assertThatThrownBy(() -> consumer.onEvent(record(businessId.toString(),
                payload(businessId, "REJECTED", UUID.randomUUID(), null, "\"" + PII_EMAIL_FIXTURE + "\""))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("REJECTED khong co reason")
                .hasMessageContaining("ownerEmail")
                .hasMessageContaining("len=")
                .hasMessageNotContaining("secret.owner")
                .hasMessageNotContaining("Cong ty ABC");
    }

    @Test
    void thieuField_messageChiCoTenKey() {
        UUID businessId = UUID.randomUUID();
        String noCompany = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"businessId\":\"" + businessId
                + "\",\"decision\":\"APPROVED\",\"ownerEmail\":\"" + PII_EMAIL_FIXTURE + "\"}";
        assertThatThrownBy(() -> consumer.onEvent(record(businessId.toString(), noCompany)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Thieu companyName")
                .hasMessageContaining("ownerEmail")
                .hasMessageNotContaining("secret.owner");
    }

    @Test
    void uuidSai_messageKhongInGiaTri() {
        String badUuid = "{\"eventId\":\"" + PII_EMAIL_FIXTURE + "\"}";
        assertThatThrownBy(() -> consumer.onEvent(record("k", badUuid)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("eventId khong phai UUID")
                .hasMessageNotContaining("secret.owner");
    }

    @Test
    void jsonHong_coEmail_messageKhongChuaSource() {
        String broken = "{\"ownerEmail\":\"" + PII_EMAIL_FIXTURE + "\", hong";
        assertThatThrownBy(() -> consumer.onEvent(record("k", broken)))
                // IllegalArgumentException -> khong retry, vao thang DLT; khong kem cause (token loi).
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasNoCause()
                .hasMessage("Payload khong phai JSON hop le (len=" + broken.length() + ")");
        verify(sender, never()).send(any());
    }

    @Test
    void jsonHong_tokenLaChuaEmail_khongLo() {
        String broken = "{\"ownerEmail\": secret.owner@example.test}";
        assertThatThrownBy(() -> consumer.onEvent(record("k", broken)))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasNoCause()
                .hasMessageNotContaining("secret");
    }

    @Test
    void ownerUserIdSaiUuid_messageKhongInGiaTri() {
        UUID businessId = UUID.randomUUID();
        String p = payload(businessId, "APPROVED", null, null).replace("\"ownerUserId\":null",
                "\"ownerUserId\":\"" + PII_EMAIL_FIXTURE + "\"");
        assertThatThrownBy(() -> consumer.onEvent(record(businessId.toString(), p)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("ownerUserId khong phai UUID")
                .hasMessageNotContaining("secret.owner");
        verify(sender, never()).send(any());
    }

    private String payload(UUID businessId, String decision, UUID ownerUserId, String reason, String emailJson) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"businessId\":\"" + businessId
                + "\",\"decision\":\"" + decision + "\",\"companyName\":\"Cong ty ABC\""
                + ",\"ownerUserId\":" + (ownerUserId == null ? "null" : "\"" + ownerUserId + "\"")
                + ",\"ownerEmail\":" + emailJson
                + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}";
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
