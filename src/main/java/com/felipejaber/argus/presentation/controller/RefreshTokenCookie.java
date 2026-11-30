package com.felipejaber.argus.presentation.controller;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.felipejaber.argus.infra.config.security.config.SecurityConfig;

/**
 * Cookie do refresh token: HttpOnly (JavaScript não lê, nem um XSS), SameSite=Strict (outros sites não enviam)
 * e restrito ao caminho de autenticação (não vai junto nas outras requisições).
 */
@Component
public class RefreshTokenCookie {

    public static final String NAME = "argus_refresh";

    private final boolean secure;
    private final Duration maxAge;

    public RefreshTokenCookie(@Value("${argus.security.cookie-secure}") boolean secure,
            @Value("${jwt.refresh-expiration}") long refreshExpirationInMillis) {
        this.secure = secure;
        this.maxAge = Duration.ofMillis(refreshExpirationInMillis);
    }

    public String create(String value) {
        return build(value, maxAge);
    }

    public String clear() {
        return build("", Duration.ZERO);
    }

    private String build(String value, Duration age) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(SecurityConfig.AUTH_BASE)
                .maxAge(age)
                .build()
                .toString();
    }
}
