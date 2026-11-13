package com.influencer.notification.core.application.service;

import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.domain.exception.DuplicateDeviceTokenException;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.model.DeviceToken;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceManagementServiceTest {

    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-08T10:00:00Z");
    private static final Clock FIXED = Clock.fixed(NOW, ZoneOffset.UTC);

    private InMemoryDeviceTokens devices;
    private DeviceManagementService service;

    @BeforeEach
    void setUp() {
        devices = new InMemoryDeviceTokens();
        service = new DeviceManagementService(devices, FIXED);
    }

    @Test
    void registerTokenMoi_tra201Domain() {
        DeviceToken token = service.register(USER_A, "fcm-abc", "android");

        assertThat(token.getId()).isNotNull();
        assertThat(token.getUserId()).isEqualTo(USER_A);
        assertThat(token.getPlatform()).isEqualTo("ANDROID");
        assertThat(token.getCreatedAt()).isEqualTo(NOW);
        assertThat(devices.store).hasSize(1);
    }

    @Test
    void registerCungUser_cungToken_taoLaiKhongTrung() {
        service.register(USER_A, "fcm-abc", "ANDROID");
        DeviceToken again = service.register(USER_A, "fcm-abc", "IOS");

        assertThat(again.getPlatform()).isEqualTo("IOS");
        assertThat(devices.store).hasSize(1);
    }

    @Test
    void registerTokenThuocUserKhac_nemDuplicate() {
        service.register(USER_A, "fcm-abc", "ANDROID");

        assertThatThrownBy(() -> service.register(USER_B, "fcm-abc", "ANDROID"))
                .isInstanceOf(DuplicateDeviceTokenException.class);
        assertThat(devices.store).hasSize(1);
        assertThat(devices.store.get(0).getUserId()).isEqualTo(USER_A);
    }

    @Test
    void registerPlatformKhongHopLe_nemIllegalArgument() {
        assertThatThrownBy(() -> service.register(USER_A, "fcm-abc", "BAT"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANDROID");
        // null -> mac dinh ANDROID
        assertThat(service.register(USER_A, "fcm-abc", null).getPlatform()).isEqualTo("ANDROID");
    }

    @Test
    void registerTokenRong_nemIllegalArgument() {
        assertThatThrownBy(() -> service.register(USER_A, "  ", "ANDROID"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void unregisterCuaChuXoaDuoc() {
        service.register(USER_A, "fcm-abc", "ANDROID");

        service.unregister(USER_A, "fcm-abc");

        assertThat(devices.store).isEmpty();
    }

    @Test
    void unregisterNotifCuaUserKhac_khongXoa_nemNotFound() {
        service.register(USER_A, "fcm-abc", "ANDROID");

        assertThatThrownBy(() -> service.unregister(USER_B, "fcm-abc"))
                .isInstanceOf(NotificationNotFoundException.class);
        assertThat(devices.store).hasSize(1);
    }

    @Test
    void unregisterTokenKhongTonTai_nemNotFound() {
        assertThatThrownBy(() -> service.unregister(USER_A, "khong-ton-tai"))
                .isInstanceOf(NotificationNotFoundException.class);
    }

    /** Fake nho — khong JPA/Mockito (core pure Java). */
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
}
