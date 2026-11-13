package com.influencer.notification.infra.firebase;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Firebase Cloud Messaging config. Gia tri dat trong env
 * FIREBASE_CREDENTIALS_JSON (start-notification.bat) — khong dat trong repo.
 *
 * <p>enabled=false la gate bat buoc; credentials/file key khong tu dong bat FCM.</p>
 */
@ConfigurationProperties(prefix = "app.firebase")
public record FirebaseProperties(boolean enabled, String credentialsJson) {
}
