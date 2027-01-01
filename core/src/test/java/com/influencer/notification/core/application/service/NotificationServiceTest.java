package com.influencer.notification.core.application.service;

import com.influencer.notification.core.application.port.in.GetNotificationQuery;
import com.influencer.notification.core.application.port.in.SendNotificationUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.model.DeviceToken;
import com.influencer.notification.core.domain.model.Notification;
import com.influencer.notification.core.domain.model.NotificationChannel;
import com.influencer.notification.core.domain.model.NotificationDelivery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationServiceTest {

    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-08T10:00:00Z");
    private static final Clock FIXED = Clock.fixed(NOW, ZoneOffset.UTC);

    private InMemoryNotifications notifications;
    private InMemoryDeviceTokens deviceTokens;
    private RecordingOutbox outbox;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        notifications = new InMemoryNotifications();
        deviceTokens = new InMemoryDeviceTokens();
        outbox = new RecordingOutbox();
        service = new NotificationService(notifications, deviceTokens, outbox, FIXED);
    }

    @Test
    void sendCoDevice_queuePushVaLuuLichSu() {
        deviceTokens.save(DeviceToken.create(USER_A, "fcm-1", "ANDROID", NOW));

        SendNotificationUseCase.SendResult result = service.send(
                USER_A, "Chien dich moi", "Ban duoc moi", "INVITATION",
                Map.of("kocId", "koc-1"));

        assertThat(result.sent()).isZero();
        assertThat(result.failed()).isZero();
        assertThat(result.queued()).isEqualTo(1);
        assertThat(result.status()).isEqualTo("QUEUED");
        assertThat(notifications.store).hasSize(1);
        Notification saved = notifications.store.get(0);
        assertThat(saved.getUserId()).isEqualTo(USER_A);
        assertThat(saved.getData()).isEqualTo("{\"kocId\":\"koc-1\"}");
        assertThat(result.notificationId()).isEqualTo(saved.getId());
        assertThat(outbox.deliveries).singleElement().satisfies(delivery -> {
            assertThat(delivery.channel()).isEqualTo(NotificationChannel.PUSH);
            assertThat(delivery.recipient()).isEqualTo("fcm-1");
            assertThat(delivery.notificationId()).isEqualTo(saved.getId());
        });
    }

    @Test
    void sendKhongDevice_vanLuuLichSu_sent0() {
        SendNotificationUseCase.SendResult result =
                service.send(USER_A, "Tieu de", "Noi dung", null, null);

        assertThat(result.sent()).isZero();
        assertThat(result.failed()).isZero();
        assertThat(result.queued()).isZero();
        assertThat(result.status()).isEqualTo("IN_APP_ONLY");
        assertThat(notifications.store).hasSize(1);
        assertThat(outbox.deliveries).isEmpty();
    }

    @Test
    void sendTieuDeRong_nemIllegalArgument() {
        assertThatThrownBy(() -> service.send(USER_A, " ", "B", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.send(USER_A, "T", "", null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void listPhanTrang_gioiHan100() {
        for (int i = 0; i < 5; i++) {
            notifications.save(Notification.create(USER_A, "T" + i, "B", null, null, NOW));
        }

        GetNotificationQuery.NotificationPage page = service.list(USER_A, 0, 2);
        assertThat(page.content()).hasSize(2);
        assertThat(page.totalElements()).isEqualTo(5);
        assertThat(page.size()).isEqualTo(2);

        GetNotificationQuery.NotificationPage huge = service.list(USER_A, -1, 9999);
        assertThat(huge.page()).isZero();
        assertThat(huge.size()).isEqualTo(100);
    }

    @Test
    void listPageLonNhatKhongTran_offsetDung() {
        // 21474836 * 100 = 2_147_483_600 <= Integer.MAX_VALUE -> hop le, khong am.
        GetNotificationQuery.NotificationPage page = service.list(USER_A, 21_474_836, 100);
        assertThat(page.page()).isEqualTo(21_474_836);
        assertThat(notifications.lastOffset).isEqualTo(2_147_483_600);
    }

    @Test
    void listPageTranInt_nemIllegalArgument_khongGoiDb() {
        assertThatThrownBy(() -> service.list(USER_A, 21_474_837, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.list(USER_A, Integer.MAX_VALUE, 100))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(notifications.lastOffset).isNull();
    }

    @Test
    void sendDataCoKyTuDieuKhien_escapeDungChuanJson() {
        service.send(USER_A, "T", "B", null,
                Map.of("note", "a\"b\\c\nd\re\tf\bg\fh\u0001i\u001fj"));

        assertThat(notifications.store.get(0).getData())
                .isEqualTo("{\"note\":\"a\\\"b\\\\c\\nd\\re\\tf\\bg\\fh\\u0001i\\u001fj\"}");
    }

    @Test
    void sendDataUnicodeKhongDieuKhien_giuNguyen() {
        service.send(USER_A, "T", "B", null, Map.of("k\"ey", "Đơn 🎉 \u007f"));

        assertThat(notifications.store.get(0).getData()).isEqualTo("{\"k\\\"ey\":\"Đơn 🎉 \u007f\"}");
    }

    @Test
    void listChiLayCuaUserGoi() {
        notifications.save(Notification.create(USER_A, "Cua A", "B", null, null, NOW));
        notifications.save(Notification.create(USER_B, "Cua B", "B", null, null, NOW));

        GetNotificationQuery.NotificationPage page = service.list(USER_A, 0, 10);

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().get(0).getTitle()).isEqualTo("Cua A");
    }

    @Test
    void markReadCuaChu_thanhCong() {
        Notification saved = notifications.save(
                Notification.create(USER_A, "T", "B", null, null, NOW));

        Notification read = service.markRead(USER_A, saved.getId());

        assertThat(read.isRead()).isTrue();
        assertThat(notifications.store.get(0).isRead()).isTrue();
    }

    @Test
    void markReadNotifUserKhac_nemNotFound() {
        Notification saved = notifications.save(
                Notification.create(USER_A, "T", "B", null, null, NOW));

        assertThatThrownBy(() -> service.markRead(USER_B, saved.getId()))
                .isInstanceOf(NotificationNotFoundException.class);
        assertThat(notifications.store.get(0).isRead()).isFalse();
    }

    // ===== durable delivery outbox =====

    @Test
    void sendCoEmail_queueEmailKhongGoiGateway() {
        var result = service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "Ho so duoc duyet", "Chao Moc Skin", "BUSINESS_PROFILE_APPROVED",
                null, "owner@mocskin.vn"));

        assertThat(result.notificationId()).isNotNull();
        assertThat(result.queued()).isEqualTo(1);
        assertThat(outbox.deliveries).singleElement().satisfies(delivery -> {
            assertThat(delivery.channel()).isEqualTo(NotificationChannel.EMAIL);
            assertThat(delivery.recipient()).isEqualTo("owner@mocskin.vn");
        });
        assertThat(notifications.store).hasSize(1);
    }

    @Test
    void sendEmailRong_khongQueueEmail() {
        service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "Tieu de", "Noi dung", null, null, "  "));

        assertThat(outbox.deliveries).isEmpty();
        assertThat(notifications.store).hasSize(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"not-an-email", "a@", "a@@example.test",
            "koc@example..test", "koc@example.test\nBcc: x@example.test"})
    void sendEmailSaiDinhDang_vanLuuInApp_boKenhEmail(String email) {
        var result = service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "T", "B", null, null, email));

        assertThat(result.queued()).isZero();
        assertThat(result.status()).isEqualTo("IN_APP_ONLY");
        assertThat(outbox.deliveries).isEmpty();
        assertThat(notifications.store).hasSize(1);
    }

    @Test
    void sendEmailQua500KyTu_vanLuuInApp_boKenhEmail() {
        var result = service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "T", "B", null, null, "a".repeat(488) + "@example.test"));

        assertThat(result.status()).isEqualTo("IN_APP_ONLY");
        assertThat(outbox.deliveries).isEmpty();
        assertThat(notifications.store).hasSize(1);
    }

    @Test
    void sendEmailSai_coDevice_chiQueuePush() {
        deviceTokens.save(DeviceToken.create(USER_A, "fcm-1", "ANDROID", NOW));

        var result = service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "T", "B", null, null, "not-an-email"));

        assertThat(result.queued()).isEqualTo(1);
        assertThat(outbox.deliveries).extracting(NotificationDelivery::channel)
                .containsExactly(NotificationChannel.PUSH);
    }

    @Test
    void sendEmailCoKhoangTrang2Dau_stripRoiQueue() {
        service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "T", "B", null, null, "  owner@example.test "));

        assertThat(outbox.deliveries).singleElement()
                .satisfies(d -> assertThat(d.recipient()).isEqualTo("owner@example.test"));
    }

    @Test
    void sendCoPushVaEmail_queueTungRecipient() {
        deviceTokens.save(DeviceToken.create(USER_A, "fcm-1", "ANDROID", NOW));

        var result = service.send(new SendNotificationUseCase.SendCommand(
                USER_A, "T", "B", null, null, "owner@example.com"));

        assertThat(result.notificationId()).isNotNull();
        assertThat(result.queued()).isEqualTo(2);
        assertThat(outbox.deliveries)
                .extracting(NotificationDelivery::channel)
                .containsExactly(NotificationChannel.PUSH, NotificationChannel.EMAIL);
        assertThat(notifications.store).hasSize(1);
    }

    /** Fake nho — khong JPA/Mockito (core pure Java). */
    private static final class InMemoryNotifications implements NotificationRepositoryPort {
        private final List<Notification> store = new ArrayList<>();
        private Integer lastOffset;

        @Override
        public Notification save(Notification notification) {
            store.removeIf(n -> n.getId().equals(notification.getId()));
            store.add(notification);
            return notification;
        }

        @Override
        public Optional<Notification> findByIdAndUserId(UUID id, UUID userId) {
            return store.stream()
                    .filter(n -> n.getId().equals(id) && n.getUserId().equals(userId))
                    .findFirst();
        }

        @Override
        public List<Notification> findByUserId(UUID userId, int offset, int limit) {
            lastOffset = offset;
            return store.stream()
                    .sorted(Comparator.comparing(Notification::getCreatedAt).reversed())
                    .filter(n -> n.getUserId().equals(userId))
                    .skip(offset)
                    .limit(limit)
                    .toList();
        }

        @Override
        public long countByUserId(UUID userId) {
            return store.stream().filter(n -> n.getUserId().equals(userId)).count();
        }

        @Override
        public long countUnreadByUserId(UUID userId) {
            return store.stream().filter(n -> n.getUserId().equals(userId) && !n.isRead()).count();
        }
    }

    private static final class InMemoryDeviceTokens implements DeviceTokenRepositoryPort {
        private final List<DeviceToken> store = new ArrayList<>();

        @Override
        public DeviceToken save(DeviceToken deviceToken) {
            store.removeIf(existing -> existing.getToken().equals(deviceToken.getToken()));
            store.add(deviceToken);
            return deviceToken;
        }

        @Override
        public Optional<DeviceToken> findByToken(String token) {
            return store.stream().filter(t -> t.getToken().equals(token)).findFirst();
        }

        @Override
        public List<DeviceToken> findAllByUserId(UUID userId) {
            return store.stream().filter(t -> t.getUserId().equals(userId)).toList();
        }

        @Override
        public void deleteByToken(String token) {
            store.removeIf(t -> t.getToken().equals(token));
        }
    }

    private static final class RecordingOutbox implements NotificationDeliveryOutboxPort {
        private final List<NotificationDelivery> deliveries = new ArrayList<>();

        @Override
        public void enqueueAll(List<NotificationDelivery> deliveries) {
            this.deliveries.addAll(deliveries);
        }
    }
}
