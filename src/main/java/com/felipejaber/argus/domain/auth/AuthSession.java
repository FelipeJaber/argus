package com.felipejaber.argus.domain.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.felipejaber.argus.domain.shared.Hashing;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Sessão de login (um dispositivo). O access token JWT aponta para ela pelo claim {@code sid}: revogar a sessão
 * invalida o token na hora. O refresh token fica só como hash e troca a cada uso (rotação).
 */
@Getter
@Entity
@Table(name = "auth_sessions", indexes = @Index(name = "ix_auth_sessions_user", columnList = "user_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuthSession {

    /** Tempo máximo de uma sessão, mesmo com renovações. */
    public static final Duration MAX_LIFETIME = Duration.ofDays(30);
    /** Janela em que o token anterior ainda é aceito (duas abas renovando ao mesmo tempo). */
    public static final Duration REUSE_GRACE = Duration.ofSeconds(10);

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "refresh_token_hash", nullable = false, length = 64)
    private String refreshTokenHash;

    @Column(name = "previous_token_hash", length = 64)
    private String previousTokenHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "rotated_at")
    private Instant rotatedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "max_expires_at", nullable = false, updatable = false)
    private Instant maxExpiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "revoked_reason", length = 30)
    private RevocationReason revokedReason;

    @Column(name = "user_agent", length = 255)
    private String userAgent;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Version
    @Column(nullable = false)
    private Long version;

    public AuthSession(UUID id, User user, String refreshTokenHash, Instant now, Duration ttl, String userAgent,
            String ipAddress) {
        this.id = Objects.requireNonNull(id);
        this.user = Objects.requireNonNull(user);
        this.refreshTokenHash = Objects.requireNonNull(refreshTokenHash);
        this.createdAt = now;
        this.maxExpiresAt = now.plus(MAX_LIFETIME);
        this.expiresAt = min(now.plus(ttl), maxExpiresAt);
        this.userAgent = truncate(userAgent, 255);
        this.ipAddress = truncate(ipAddress, 45);
    }

    public boolean isActive(Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }

    /** Última atividade: a última renovação do token (a cada poucos minutos de uso) ou, sem renovação, o login. */
    public Instant getLastActiveAt() {
        return rotatedAt != null ? rotatedAt : createdAt;
    }

    public boolean matchesCurrent(String tokenHash) {
        return Hashing.equalsConstantTime(refreshTokenHash, tokenHash);
    }

    /** Token anterior apresentado logo depois de uma rotação: corrida entre abas, não roubo. */
    public boolean matchesRecentPrevious(String tokenHash, Instant now) {
        return previousTokenHash != null && rotatedAt != null
                && now.isBefore(rotatedAt.plus(REUSE_GRACE))
                && Hashing.equalsConstantTime(previousTokenHash, tokenHash);
    }

    /** Troca o refresh token e estende a validade (deslizante, até o tempo máximo da sessão). */
    public void rotate(String newTokenHash, Instant now, Duration ttl) {
        this.previousTokenHash = this.refreshTokenHash;
        this.refreshTokenHash = Objects.requireNonNull(newTokenHash);
        this.rotatedAt = now;
        this.expiresAt = min(now.plus(ttl), maxExpiresAt);
    }

    public void revoke(RevocationReason reason, Instant now) {
        if (revokedAt == null) {
            this.revokedAt = now;
            this.revokedReason = reason;
        }
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
