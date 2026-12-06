package com.felipejaber.argus.domain.auth;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.felipejaber.argus.domain.shared.Hashing;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Segundo fator do login (MFA): depois da senha certa, um código de 6 dígitos vai para o e-mail da pessoa. O código
 * fica só como hash, vale por poucos minutos e aceita poucas tentativas; usado ou esgotado, não vale mais.
 */
@Getter
@Entity
@Table(name = "login_challenges")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginChallenge {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "code_hash", nullable = false, length = 64, updatable = false)
    private String codeHash;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private int attempts;

    /** Preenchido quando o código é aceito ou quando as tentativas acabam. */
    @Column(name = "closed_at")
    private Instant closedAt;

    public LoginChallenge(UUID id, User user, String code, Instant createdAt, Instant expiresAt) {
        this.id = Objects.requireNonNull(id);
        this.user = Objects.requireNonNull(user);
        this.codeHash = hash(id, code);
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public boolean isUsable(Instant now) {
        return closedAt == null && now.isBefore(expiresAt);
    }

    /**
     * Confere o código. Errado, conta uma tentativa e, na última, encerra o desafio. Certo, encerra o desafio (o
     * código não pode ser usado de novo).
     */
    public boolean verify(String code, int maxAttempts, Instant now) {
        if (code != null && Hashing.equalsConstantTime(codeHash, hash(id, code.trim()))) {
            closedAt = now;
            return true;
        }
        attempts++;
        if (attempts >= maxAttempts) {
            closedAt = now;
        }
        return false;
    }

    private static String hash(UUID id, String code) {
        return Hashing.sha256(id + ":" + code);
    }
}
