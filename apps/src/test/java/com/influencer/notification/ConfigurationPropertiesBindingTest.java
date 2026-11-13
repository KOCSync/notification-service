// notification-service/apps/src/test/java/com/influencer/notification/ConfigurationPropertiesBindingTest.java
package com.influencer.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.influencer.notification.api.security.WebSecurityProperties;
import com.influencer.notification.infra.delivery.NotificationDeliveryOutboxProperties;
import com.influencer.notification.infra.email.EmailProperties;
import com.influencer.notification.infra.email.GmailSmtpAdapter;
import com.influencer.notification.infra.firebase.FirebaseProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

class ConfigurationPropertiesBindingTest {

    @Configuration
    @EnableConfigurationProperties
    @ConfigurationPropertiesScan("com.influencer.notification")
    @ComponentScan("com.influencer.notification.infra.email")
    static class ScanConfig {
    }

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner()
                    .withUserConfiguration(ScanConfig.class)
                    // ApplicationContextRunner khong load application.yml — cac record
                    // co compact-constructor validation (delivery-outbox) can gia tri
                    // hop le de binding khong bi tu choi.
                    .withPropertyValues(
                            "app.delivery-outbox.batch-size=10",
                            "app.delivery-outbox.max-attempts=5",
                            "app.delivery-outbox.lease=90s",
                            "app.delivery-outbox.retention=30d");

    @Test
    void allConfigurationPropertiesBeansBind() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(FirebaseProperties.class);
            assertThat(context).hasSingleBean(EmailProperties.class);
            assertThat(context).hasSingleBean(NotificationDeliveryOutboxProperties.class);
            assertThat(context).hasSingleBean(WebSecurityProperties.class);
        });
    }

    @Test
    void deliveryOutboxInvalidValue_failsContext() {
        runner.withPropertyValues("app.delivery-outbox.lease=0")
                .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("app.delivery-outbox.batch-size=0")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void gmailSmtpAdapterLaBean_bootKhongCanConfigEmail() {
        // Runner khong set app.email.* — enabled=false, host/password rong.
        // Adapter 1 constructor @Autowired phai tao duoc bean; neu mat @Autowired,
        // 2 constructor khong annotation lam context fail ("No default constructor
        // found") — bug that da gap khi chay JAR 2026-11-13, test unit khong bat duoc.
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(GmailSmtpAdapter.class);
        });
    }

    @Test
    void configurationPropertiesClassesAreNotComponents() {
        List<Class<?>> types = List.of(
                FirebaseProperties.class,
                EmailProperties.class,
                NotificationDeliveryOutboxProperties.class,
                WebSecurityProperties.class);
        for (Class<?> type : types) {
            assertThat(type.isAnnotationPresent(Component.class))
                    .as(type.getSimpleName() + " không được là @Component")
                    .isFalse();
        }
    }
}
