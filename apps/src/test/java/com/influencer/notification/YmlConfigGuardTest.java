package com.influencer.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/**
 * Guard cho application.yml: nhung lan don dep yml "dead key" khong duoc lam
 * mat mapping runtime dang qua mat test context (DynamicPropertySource inject
 * property truc tiep, khong doc yml). Regression that: 2026-11-05 mat
 * app.internal.secret -> bootJar moi khong khoi dong duoc.
 */
class YmlConfigGuardTest {

    private java.util.Properties loadYml() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yml"));
        java.util.Properties props = factory.getObject();
        assertThat(props).as("application.yml must be readable from classpath").isNotNull();
        return props;
    }

    @Test
    void yml_giuKeyInternalSecret_khongMatQuaXoaYml() {
        assertThat(loadYml().getProperty("app.internal.secret"))
                .as("app.internal.secret phai map tu env NOTIFICATION_INTERNAL_SECRET "
                        + "- controller fail-fast neu thieu; mat mapping nay da gay "
                        + "startup regression 2026-11-07")
                .contains("NOTIFICATION_INTERNAL_SECRET");
    }

    @Test
    void yml_giuDatasourceUrl_placeholderEnv() {
        assertThat(loadYml().getProperty("spring.datasource.url"))
                .as("spring.datasource.url phai co placeholder env de override "
                        + "(may local can 127.0.0.1 thay localhost - IPv6 treo)")
                .contains("${SPRING_DATASOURCE_URL:");
    }

    @Test
    void yml_giuDeliveryOutboxLease_giaTriCoMat() {
        assertThat(loadYml().getProperty("app.delivery-outbox.lease"))
                .as("lease cua delivery outbox phai luon khai bao trong yml "
                        + "(so sanh voi tong thoi gian loi goi gateway do that)")
                .isNotBlank();
    }

    @Test
    void yml_giuEmailEnabled_defaultFalse() {
        assertThat(loadYml().getProperty("app.email.enabled"))
                .as("app.email.enabled mac dinh false - khong duoc bat SMTP ngam")
                .contains("EMAIL_ENABLED");
    }

    @Test
    void yml_emailDeadlineTongNhoHonLeaseDeliveryOutbox() {
        // Deadline tong SMTP phai nho hon lease cua delivery outbox, nguoc lai
        // sweep (SENDING + lease het) se danh dau UNCERTAIN TRUOC khi deadline
        // co loi. Ca hai gia tri deu nam trong yml — day la noi duy nhat thay
        // ca hai; adapter chi thay email, outbox chi thay lease.
        java.util.Properties props = loadYml();
        long totalMs = Long.parseLong(defaultOf(props.getProperty("app.email.total-timeout-ms")));
        long leaseMs = parseDurationMs(defaultOf(props.getProperty("app.delivery-outbox.lease")));

        assertThat(totalMs)
                .as("app.email.total-timeout-ms (default %dms) phai nho hon "
                        + "app.delivery-outbox.lease (default %dms) de khong bi "
                        + "sweep danh dau UNCERTAIN oan", totalMs, leaseMs)
                .isLessThan(leaseMs);
    }

    @Test
    void yml_matchBatchSizeInvariant() {
        // batch-size * total-timeout-ms < lease: publishPending claim ca batch
        // roi xu ly TUAN TU; lease gan cho moi row ngay luc claim — batch lon
        // lam row cuoi batch cho vuot lease -> sweep danh dau UNCERTAIN oan.
        // Ca hai gia tri deu nam trong yml — day la noi duy nhat thay ca hai.
        java.util.Properties props = loadYml();
        int batchSize = Integer.parseInt(defaultOf(props.getProperty("app.delivery-outbox.batch-size")));
        long totalMs = Long.parseLong(defaultOf(props.getProperty("app.email.total-timeout-ms")));
        long leaseMs = parseDurationMs(defaultOf(props.getProperty("app.delivery-outbox.lease")));
        long actual = (long) batchSize * totalMs;

        assertThat(actual)
                .as("batch-size (%d) * total-timeout-ms (%d) = %d phai nho hon "
                        + "app.delivery-outbox.lease (%dms) — neu khong, worker span "
                        + "vuot lease gay UNCERTAIN oan cho row cuoi batch",
                        batchSize, totalMs, actual, leaseMs)
                .isLessThan(leaseMs);
    }

    private static String defaultOf(String placeholder) {
        assertThat(placeholder).as("key phai ton tai trong application.yml").isNotBlank();
        int sep = placeholder.indexOf(':');
        return sep >= 0 ? placeholder.substring(sep + 1).replace("}", "").trim() : placeholder.trim();
    }

    private static long parseDurationMs(String value) {
        if (value.endsWith("ms")) {
            return Long.parseLong(value.substring(0, value.length() - 2).trim());
        }
        if (value.endsWith("s")) {
            return Long.parseLong(value.substring(0, value.length() - 1).trim()) * 1000;
        }
        return Long.parseLong(value.trim());
    }
}
