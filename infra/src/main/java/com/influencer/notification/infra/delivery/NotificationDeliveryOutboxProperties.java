package com.influencer.notification.infra.delivery;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app.delivery-outbox")
public record NotificationDeliveryOutboxProperties(int batchSize,
                                                   int maxAttempts,
                                                   Duration lease,
                                                   Duration retention) {

    public NotificationDeliveryOutboxProperties {
        if (batchSize <= 0 || maxAttempts <= 0) {
            throw new IllegalArgumentException("delivery outbox batch/max-attempts must be positive");
        }
        if (lease == null || lease.isNegative() || lease.isZero()) {
            throw new IllegalArgumentException("delivery outbox lease must be positive");
        }
        if (retention == null || retention.isNegative() || retention.isZero()) {
            throw new IllegalArgumentException("delivery outbox retention must be positive");
        }
    }
}
