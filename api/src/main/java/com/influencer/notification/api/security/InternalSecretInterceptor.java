package com.influencer.notification.api.security;

import com.influencer.notification.core.domain.exception.OperationNotPermittedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Kiem X-Internal-Secret cho /api/v1/internal/** TRUOC khi Spring doc/validate body.
 *
 * <p>Neu chi kiem trong controller thi @Valid @RequestBody chay truoc -> caller khong co secret
 * van nhan 400 kem chi tiet field. preHandle chay sau khi chon handler, truoc khi resolve tham so.
 * Exception nem ra duoc GlobalExceptionHandler map thanh 403 NOTI_004. Controller van giu kiem
 * secret rieng (phong khi interceptor khong duoc dang ky).</p>
 */
@Component
public class InternalSecretInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    public static final String HEADER = "X-Internal-Secret";
    static final String INTERNAL_PATHS = "/api/v1/internal/**";

    private final byte[] internalSecret;

    public InternalSecretInterceptor(@Value("${app.internal.secret}") String internalSecret) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.internal.secret (NOTIFICATION_INTERNAL_SECRET) is required for internal endpoints");
        }
        this.internalSecret = internalSecret.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns(INTERNAL_PATHS);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        if (!matches(request.getHeader(HEADER))) {
            throw new OperationNotPermittedException("Invalid internal secret");
        }
        return true;
    }

    /** So sanh constant-time de khong do duoc secret qua timing. */
    private boolean matches(String secret) {
        return secret != null
                && MessageDigest.isEqual(internalSecret, secret.getBytes(StandardCharsets.UTF_8));
    }
}
