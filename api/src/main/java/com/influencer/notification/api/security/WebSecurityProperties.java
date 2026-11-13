package com.influencer.notification.api.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWKS verify token identity-service + CORS origins. */
@ConfigurationProperties(prefix = "app.security")
public record WebSecurityProperties(String jwkSetUri, String allowedOrigins) {
}
