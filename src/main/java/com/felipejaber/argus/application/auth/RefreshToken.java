package com.felipejaber.argus.application.auth;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

import com.felipejaber.argus.domain.shared.Hashing;

/**
 * Refresh token opaco no formato {@code <id-da-sessão>.<segredo aleatório de 256 bits>}.
 * O id localiza a sessão; o banco guarda só o SHA-256 do segredo.
 */
public record RefreshToken(UUID sessionId, String secret) {

    private static final SecureRandom RANDOM = new SecureRandom();

    public static RefreshToken generate(UUID sessionId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new RefreshToken(sessionId, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    public static Optional<RefreshToken> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        int dot = raw.indexOf('.');
        if (dot <= 0 || dot == raw.length() - 1) {
            return Optional.empty();
        }
        try {
            return Optional.of(new RefreshToken(UUID.fromString(raw.substring(0, dot)), raw.substring(dot + 1)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Valor enviado ao navegador (cookie). */
    public String value() {
        return sessionId + "." + secret;
    }

    /** Valor guardado no banco. */
    public String hash() {
        return Hashing.sha256(secret);
    }

    @Override
    public String toString() {
        return "RefreshToken[sessionId=" + sessionId + ", secret=***]";
    }
}
