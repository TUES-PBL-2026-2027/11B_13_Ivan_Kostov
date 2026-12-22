package com.wakalrm.api.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wakalrm.jwt")
public record JwtProperties(String secret, long expirationSeconds) {
}
