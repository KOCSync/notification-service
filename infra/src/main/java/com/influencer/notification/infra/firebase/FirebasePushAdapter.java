package com.influencer.notification.infra.firebase;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.influencer.notification.core.application.port.out.DeliveryOutcome;
import com.influencer.notification.core.application.port.out.PushGatewayPort;
import com.influencer.notification.core.domain.exception.PushFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * Adapter FCM duy nhat — doc service account JSON tu classpath
 * firebase-key.json (infra/resources, bi .gitignore) hoac env
 * FIREBASE_CREDENTIALS_JSON (fallback).
 *
 * <p>Disabled mode khi ca 2 deu rong (dev/test khong can Firebase):
 * push bi bo qua (sent=0), van luu lich su notification trong DB.
 * Khi co JSON that -> init FirebaseAdmin SDK 1 lan (default app).</p>
 */
@Component
public class FirebasePushAdapter implements PushGatewayPort {

    private static final Logger log = LoggerFactory.getLogger(FirebasePushAdapter.class);

    private final FirebaseMessaging messaging; // null = disabled
    private final boolean enabled;

    public FirebasePushAdapter(FirebaseProperties properties) {
        if (!properties.enabled()) {
            this.messaging = null;
            this.enabled = false;
            log.warn("FCM DISABLED — app.firebase.enabled=false");
            return;
        }
        String credentialsJson = readKeyFromClasspath();
        if (credentialsJson == null || credentialsJson.isBlank()) {
            credentialsJson = properties.credentialsJson();
        }
        if (credentialsJson == null || credentialsJson.isBlank()) {
            this.messaging = null;
            this.enabled = false;
            log.warn("FCM DISABLED — khong tim thay firebase-key.json cung FIREBASE_CREDENTIALS_JSON");
            return;
        }
        try {
            GoogleCredentials credentials = GoogleCredentials.fromStream(
                    new ByteArrayInputStream(credentialsJson.getBytes(StandardCharsets.UTF_8)));
            // Timeout tường minh 20s trên HTTP client: đảm bảo lease 90s
            // của delivery outbox luôn dài hơn thời gian gateway có thể chạy,
            // không phụ thuộc vào mặc định của SDK (có đổi theo phiên bản).
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(credentials)
                    .setConnectTimeout(20_000)
                    .setReadTimeout(20_000)
                    .build();
            FirebaseApp app = FirebaseApp.getApps().isEmpty()
                    ? FirebaseApp.initializeApp(options)
                    : FirebaseApp.getInstance();
            this.messaging = FirebaseMessaging.getInstance(app);
            this.enabled = true;
            log.info("FCM enabled — Firebase project {}", credentials.getQuotaProjectId());
        } catch (Exception e) {
            // Credentials sai/khong doc duoc -> khong cho khoi dong (fail-fast).
            throw new IllegalStateException("Firebase credentials khong hop le", e);
        }
    }

    private static String readKeyFromClasspath() {
        try (java.io.InputStream in = FirebasePushAdapter.class.getResourceAsStream("/firebase-key.json")) {
            if (in == null) {
                return null;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public DeliveryOutcome send(String token, String title, String body,
                                Map<String, String> data, UUID deliveryId) {
        if (!enabled) {
            return DeliveryOutcome.skipped();
        }
        Message.Builder builder = Message.builder()
                .putAllData(data == null ? Map.of() : data)
                .putData("deliveryId", deliveryId.toString())
                .setNotification(com.google.firebase.messaging.Notification.builder()
                        .setTitle(title)
                        .setBody(body)
                        .build())
                .setToken(token);
        try {
            return DeliveryOutcome.delivered(messaging.send(builder.build()));
        } catch (FirebaseMessagingException e) {
            throw new PushFailedException("FCM loi: " + e.getMessage(), e);
        }
    }
}
