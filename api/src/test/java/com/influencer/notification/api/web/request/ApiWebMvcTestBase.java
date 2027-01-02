package com.influencer.notification.api.web.request;

import com.influencer.notification.api.security.InternalSecretInterceptor;
import com.influencer.notification.api.security.SecurityConfig;
import com.influencer.notification.api.web.DeviceController;
import com.influencer.notification.api.web.InternalNotificationController;
import com.influencer.notification.api.web.NotificationController;
import com.influencer.notification.api.web.StrictJsonMvcConfig;
import com.influencer.notification.api.web.error.GlobalExceptionHandler;
import com.influencer.notification.core.application.port.out.DeviceTokenRepositoryPort;
import com.influencer.notification.core.application.port.out.NotificationDeliveryOutboxPort;
import com.influencer.notification.core.application.port.out.NotificationRepositoryPort;
import com.influencer.notification.core.application.service.DeviceManagementService;
import com.influencer.notification.core.application.service.NotificationService;
import com.influencer.notification.core.domain.model.DeviceToken;
import com.influencer.notification.core.domain.model.Notification;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Nền chung cho test dữ liệu request đầu vào: 1 context @WebMvcTest dùng chung cho mọi controller
 * (SecurityConfig thật + GlobalExceptionHandler thật).
 *
 * <p>NotificationService và DeviceManagementService là bản THẬT (pure Java), chỉ port persistence/outbox
 * là mock — để luật clamp phân trang, chuẩn hoá platform, thuộc chủ... đi qua HTTP được kiểm luôn.
 * Không gửi email/push thật: outbox chỉ là mock, không có adapter SMTP/FCM trong context.</p>
 */
@WebMvcTest
@Import(ApiWebMvcTestBase.Wiring.class)
@TestPropertySource(properties = {
        "app.security.jwk-set-uri=http://127.0.0.1:1/never-called/jwks.json",
        "app.security.allowed-origins=http://localhost:5173",
        "app.internal.secret=" + ApiWebMvcTestBase.INTERNAL_SECRET
})
public abstract class ApiWebMvcTestBase {

    static final String INTERNAL_SECRET = "fixture-internal-secret";
    static final String SECRET_HEADER = "X-Internal-Secret";
    static final Instant NOW = Instant.parse("2027-01-01T00:00:00Z");
    static final MediaType JSON = MediaType.APPLICATION_JSON;

    @TestConfiguration
    @Import({SecurityConfig.class, GlobalExceptionHandler.class, InternalSecretInterceptor.class, StrictJsonMvcConfig.class,
            NotificationController.class, DeviceController.class, InternalNotificationController.class})
    static class Wiring {
        @Bean
        NotificationService notificationService(NotificationRepositoryPort notifications,
                                                DeviceTokenRepositoryPort deviceTokens,
                                                NotificationDeliveryOutboxPort outbox) {
            return new NotificationService(notifications, deviceTokens, outbox, Clock.fixed(NOW, ZoneOffset.UTC));
        }

        @Bean
        DeviceManagementService deviceManagementService(DeviceTokenRepositoryPort deviceTokens) {
            return new DeviceManagementService(deviceTokens, Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired protected MockMvc mvc;

    @MockitoBean protected NotificationRepositoryPort notificationRepo;
    @MockitoBean protected DeviceTokenRepositoryPort deviceRepo;
    @MockitoBean protected NotificationDeliveryOutboxPort outbox;

    @BeforeEach
    void defaultPortStubs() {
        when(notificationRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(notificationRepo.findByUserId(any(), anyInt(), anyInt())).thenReturn(List.of());
        when(notificationRepo.findByIdAndUserId(any(), any())).thenReturn(Optional.empty());
        when(deviceRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        when(deviceRepo.findByToken(any())).thenReturn(Optional.empty());
        when(deviceRepo.findAllByUserId(any())).thenReturn(List.of());
    }

    // --- JWT giả (không decode, không gọi JWKS) ---
    protected static RequestPostProcessor as(String role, UUID userId) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject(userId.toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role.toUpperCase(Locale.ROOT)));
    }

    protected static RequestPostProcessor user(UUID userId) { return as("koc", userId); }
    protected static RequestPostProcessor user() { return user(UUID.randomUUID()); }

    protected static Notification notification(UUID id, UUID userId, boolean read) {
        return Notification.restore(id, userId, "Tiêu đề", "Nội dung", "SYSTEM", "{\"k\":\"v\"}", read, NOW);
    }

    protected static DeviceToken device(UUID userId, String token) {
        return DeviceToken.restore(UUID.randomUUID(), userId, token, "ANDROID", NOW, NOW);
    }

    /** Body lỗi thống nhất của GlobalExceptionHandler. */
    protected static ResultMatcher error(int httpStatus, String code) {
        return ResultMatcher.matchAll(status().is(httpStatus), jsonPath("$.code").value(code),
                jsonPath("$.status").value(httpStatus));
    }

    protected static ResultMatcher validation() { return error(400, "REQ_001"); }
    protected static ResultMatcher malformed() { return error(400, "REQ_002"); }
    protected static ResultMatcher forbidden() { return error(403, "NOTI_004"); }
    protected static ResultMatcher notFound() { return error(404, "NOTI_001"); }
}
