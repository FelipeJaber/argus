package com.felipejaber.argus.infra.config.security;

import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTCreationException;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.user.Role;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * Emite e valida o access token (JWT HMAC512). Claims: {@code sub} (usuário), {@code sid} (sessão), {@code role},
 * {@code name} e {@code email}. Vida curta: quem permite revogar é a sessão no banco.
 */
@Slf4j
@Service
public class JwtService {

    private static final String ISSUER = "argus";

    private final Algorithm algorithm;
    private final JWTVerifier verifier;

    @Getter
    private final long expirationInMillis;

    @Getter
    private final long refreshExpirationInMillis;

    public JwtService(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration}") long expirationInMillis,
            @Value("${jwt.refresh-expiration}") long refreshExpirationInMillis
    ) {
        if (secret == null || secret.length() < 32) {
            throw new IllegalStateException("JWT secret is missing or too weak (minimum 32 characters)");
        }
        this.algorithm = Algorithm.HMAC512(secret);
        this.verifier = JWT.require(algorithm).withIssuer(ISSUER).build();
        this.expirationInMillis = expirationInMillis;
        this.refreshExpirationInMillis = refreshExpirationInMillis;
    }

    public String generateToken(CurrentUser user) {
        try {
            Instant now = Instant.now();
            return JWT.create()
                    .withIssuer(ISSUER)
                    .withSubject(user.id().toString())
                    .withClaim("sid", user.sessionId().toString())
                    .withClaim("role", user.role().name())
                    .withClaim("name", user.name())
                    .withClaim("email", user.email())
                    .withIssuedAt(now)
                    .withExpiresAt(now.plusMillis(expirationInMillis))
                    .withJWTId(UUID.randomUUID().toString())
                    .sign(algorithm);
        } catch (IllegalArgumentException | JWTCreationException e) {
            log.error("Error generating JWT token: {}", e.getClass().getSimpleName());
            throw new TokenCreationException("Error generating JWT", e);
        }
    }

    /** Valida assinatura, emissor e expiração e devolve o usuário do token. */
    public CurrentUser verify(String token) {
        try {
            DecodedJWT jwt = verifier.verify(token);
            String subject = jwt.getSubject();
            if (subject == null || subject.isBlank()) {
                throw new InvalidTokenException("Token has no subject (sub) claim");
            }
            return new CurrentUser(
                    UUID.fromString(subject),
                    jwt.getClaim("email").asString(),
                    jwt.getClaim("name").asString(),
                    Role.valueOf(jwt.getClaim("role").asString()),
                    UUID.fromString(jwt.getClaim("sid").asString()));
        } catch (JWTVerificationException | IllegalArgumentException | NullPointerException e) {
            log.debug("Invalid JWT: {}", e.getClass().getSimpleName());
            throw new InvalidTokenException("Invalid or expired JWT token", e);
        }
    }
}
