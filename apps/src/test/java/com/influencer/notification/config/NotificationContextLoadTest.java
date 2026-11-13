package com.influencer.notification.config;

import com.influencer.notification.api.security.WebSecurityProperties;
import com.influencer.notification.infra.delivery.NotificationDeliveryOutboxProperties;
import com.influencer.notification.infra.email.EmailProperties;
import com.influencer.notification.infra.firebase.FirebaseProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Context day du (@SpringBootTest): can Postgres thuc (Liquibase chay migration)
 * qua Docker compose vi infra. Khong can Kafka/Rabbit — Kafka consumer mac dinh
 * TAT va service khong co dependency AMQP; KafkaTemplate ket noi lazy.
 *
 * <p>Guard moi truong de khong chan {@code gradlew test} thong thuong tren may
 * khong co Docker. Chay: {@code RUNTIME_INFRA_TESTS=true gradlew :apps:test}.
 * Buoc buoc datasource sang 127.0.0.1 vi localhost resolve IPv6-first den
 * listener chet trong mot so may Windows.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "RUNTIME_INFRA_TESTS", matches = "true")
class NotificationContextLoadTest {

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:postgresql://127.0.0.1:5432/notification_db");
        registry.add("spring.datasource.password",
                () -> System.getenv().getOrDefault("SPRING_DATASOURCE_PASSWORD", "influencer123"));
        registry.add("app.internal.secret", () -> "test-internal-secret");
    }

    @Autowired
    private FirebaseProperties firebaseProperties;

    @Autowired
    private EmailProperties emailProperties;

    @Autowired
    private NotificationDeliveryOutboxProperties deliveryOutboxProperties;

    @Autowired
    private WebSecurityProperties webSecurityProperties;

    @Test
    void contextKhoiDong_propertiesBeansDangKyDungMotLan() {
        assertThat(firebaseProperties).isNotNull();
        assertThat(emailProperties).isNotNull();
        assertThat(deliveryOutboxProperties).isNotNull();
        assertThat(webSecurityProperties).isNotNull();

        assertThat(deliveryOutboxProperties.lease()).isPositive();
        assertThat(deliveryOutboxProperties.maxAttempts()).isPositive();
        assertThat(deliveryOutboxProperties.batchSize()).isPositive();
        assertThat(deliveryOutboxProperties.retention()).isPositive();
    }
}
