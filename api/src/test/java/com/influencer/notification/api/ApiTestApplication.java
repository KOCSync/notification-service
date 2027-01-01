package com.influencer.notification.api;

import com.influencer.notification.api.security.WebSecurityProperties;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Điểm neo cho @WebMvcTest của module api (module này không có class @SpringBootApplication).
 * Không component-scan: từng test tự @Import controller/handler/security cần dùng.
 */
@SpringBootConfiguration
@EnableConfigurationProperties(WebSecurityProperties.class)
public class ApiTestApplication {
}
