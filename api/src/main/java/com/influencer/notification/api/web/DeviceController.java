package com.influencer.notification.api.web;

import com.influencer.notification.api.web.dto.DeviceResponse;
import com.influencer.notification.api.web.dto.RegisterDeviceRequest;
import com.influencer.notification.core.application.port.in.ManageDeviceUseCase;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Dang ky / huy FCM device token — userId lay tu JWT `sub` (khong client gui). */
@RestController
@RequestMapping("/api/v1/devices")
public class DeviceController {

    private final ManageDeviceUseCase useCase;

    public DeviceController(ManageDeviceUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    public ResponseEntity<DeviceResponse> register(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody RegisterDeviceRequest request) {
        UUID userId = UUID.fromString(jwt.getSubject());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(DeviceResponse.from(useCase.register(userId, request.token(), request.platform())));
    }

    @DeleteMapping("/{token}")
    public ResponseEntity<Void> unregister(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable String token) {
        UUID userId = UUID.fromString(jwt.getSubject());
        useCase.unregister(userId, token);
        return ResponseEntity.noContent().build();
    }
}
