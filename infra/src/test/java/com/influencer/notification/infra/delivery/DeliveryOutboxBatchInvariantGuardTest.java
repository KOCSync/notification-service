package com.influencer.notification.infra.delivery;

import com.influencer.notification.infra.email.EmailProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Guard fail-fast bat invariant batch * deadline < lease — chay voi GIA TRI
 * RUNTIME thuc su (goms env override qua properties record), khac voi
 * YmlConfigGuardTest chi doc default trong application.yml.
 */
class DeliveryOutboxBatchInvariantGuardTest {

    private static NotificationDeliveryOutboxProperties outbox(int batch, Duration lease) {
        return new NotificationDeliveryOutboxProperties(batch, 5, lease, Duration.ofDays(30));
    }

    private static EmailProperties email(int totalMs) {
        return new EmailProperties("sandbox.smtp.mailtrap.io", 2525, "user", "pass",
                true, true, 5000, 10000, 10000, totalMs, null, "Influencer Marketing");
    }

    @Test
    void batchVuotInvariant_failFast() {
        assertThatThrownBy(() -> new DeliveryOutboxBatchInvariantGuard(
                outbox(2, Duration.ofSeconds(90)), email(60000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("batch invariant")
                .hasMessageContaining("120000")
                .hasMessageContaining("NOTIFICATION_DELIVERY_BATCH_SIZE");
    }

    @Test
    void batchMotMacDinh_pass() {
        assertThatCode(() -> new DeliveryOutboxBatchInvariantGuard(
                outbox(1, Duration.ofSeconds(90)), email(60000)))
                .doesNotThrowAnyException();
    }

    @Test
    void spanBangLease_failFast() {
        assertThatThrownBy(() -> new DeliveryOutboxBatchInvariantGuard(
                outbox(1, Duration.ofSeconds(90)), email(90000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("90000");
    }
}
