package com.influencer.notification.core.application.service;

import com.influencer.notification.core.application.port.in.ManageDeviceUseCase;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.domain.exception.DuplicateDeviceTokenException;
import com.influencer.notification.core.domain.exception.NotificationNotFoundException;
import com.influencer.notification.core.domain.model.DeviceToken;

import java.time.Clock;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Dang ky / huy device token FCM — guard thuoc chu khong quan ly bang SoT. */
public class DeviceManagementService implements ManageDeviceUseCase {

    private static final Set<String> PLATFORMS = Set.of("ANDROID", "IOS");

    private final DeviceTokenRepositoryPort deviceTokens;
    private final Clock clock;

    public DeviceManagementService(DeviceTokenRepositoryPort deviceTokens, Clock clock) {
        this.deviceTokens = Objects.requireNonNull(deviceTokens, "deviceTokens");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public DeviceToken register(UUID userId, String token, String platform) {
        Objects.requireNonNull(userId, "userId");
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("token is required");
        }
        String normalizedPlatform = platform == null ? "ANDROID" : platform.trim().toUpperCase(Locale.ROOT);
        if (!PLATFORMS.contains(normalizedPlatform)) {
            throw new IllegalArgumentException("platform must be ANDROID or IOS");
        }
        String normalizedToken = token.trim();
        return deviceTokens.findByToken(normalizedToken)
                .map(existing -> {
                    if (!existing.getUserId().equals(userId)) {
                        // Token da dang ky cho user khac — khong cho phep "chim".
                        throw new DuplicateDeviceTokenException("Token already registered");
                    }
                    // Cung user -> cap nhat platform neu doi (dang la DeviceToken record immutable
                    // -> xoa + tao lai la du, nhung don gian: giu vi tri, tao moi).
                    deviceTokens.deleteByToken(normalizedToken);
                    return deviceTokens.save(
                            DeviceToken.create(userId, normalizedToken, normalizedPlatform, clock.instant()));
                })
                .orElseGet(() -> deviceTokens.save(
                        DeviceToken.create(userId, normalizedToken, normalizedPlatform, clock.instant())));
    }

    @Override
    public void unregister(UUID userId, String token) {
        Objects.requireNonNull(userId, "userId");
        DeviceToken existing = deviceTokens.findByToken(token)
                .orElseThrow(() -> new NotificationNotFoundException("Device token not found"));
        if (!existing.getUserId().equals(userId)) {
            throw new NotificationNotFoundException("Device token not found");
        }
        deviceTokens.deleteByToken(token);
    }
}
