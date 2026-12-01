package com.felipejaber.argus.application.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.auth.AuthSession;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.config.security.JwtService;
import com.felipejaber.argus.infra.persistence.AuthSessionRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * Login, renovação e encerramento de sessões.
 *
 * <ul>
 *   <li><b>Access token</b>: JWT curto ligado a uma sessão ({@code sid}).</li>
 *   <li><b>Sessão</b>: uma linha por login; revogá-la invalida o access token na hora.</li>
 *   <li><b>Refresh token</b>: opaco, trocado a cada uso; reapresentar um token antigo derruba a sessão.</li>
 * </ul>
 */
@Slf4j
@Service
public class AuthService {

    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;
    private final int maxFailedLogins;
    private final Duration lockDuration;
    /** Hash usado quando o e-mail não existe, para o tempo de resposta não revelar quais contas existem. */
    private final String dummyHash;

    public AuthService(UserRepository users, AuthSessionRepository sessions, PasswordEncoder passwordEncoder,
            JwtService jwtService, Clock clock,
            @Value("${argus.security.max-failed-logins}") int maxFailedLogins,
            @Value("${argus.security.lock-minutes}") long lockMinutes) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
        this.maxFailedLogins = maxFailedLogins;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** As falhas de login precisam ser gravadas mesmo com a exceção: por isso noRollbackFor. */
    @Transactional(noRollbackFor = BusinessException.class)
    public AuthResult login(String email, String password, String userAgent, String ipAddress) {
        Instant now = clock.instant();
        User user = users.findByEmail(User.normalizeEmail(email)).orElse(null);

        if (user == null || !user.isActive()) {
            passwordEncoder.matches(password, dummyHash);
            throw invalidCredentials();
        }
        if (user.isLocked(now)) {
            throw BusinessException.tooManyRequests("ACCOUNT_LOCKED",
                    "Muitas tentativas sem sucesso. Tente novamente em alguns minutos.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            if (user.registerFailedLogin(now, maxFailedLogins, lockDuration)) {
                log.warn("User {} locked after {} failed logins", user.getId(), maxFailedLogins);
            }
            throw invalidCredentials();
        }

        user.registerSuccessfulLogin(now);
        UUID sessionId = UUID.randomUUID();
        RefreshToken refreshToken = RefreshToken.generate(sessionId);
        sessions.save(new AuthSession(sessionId, user, refreshToken.hash(), now, refreshTtl(), userAgent, ipAddress));
        log.info("User {} logged in (session {})", user.getId(), sessionId);
        return result(user, sessionId, refreshToken.value());
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public AuthResult refresh(String rawRefreshToken) {
        Instant now = clock.instant();
        RefreshToken presented = RefreshToken.parse(rawRefreshToken).orElseThrow(AuthService::invalidRefreshToken);
        AuthSession session = sessions.findWithUserById(presented.sessionId())
                .orElseThrow(AuthService::invalidRefreshToken);
        User user = session.getUser();
        if (!session.isActive(now) || !user.isActive()) {
            throw invalidRefreshToken();
        }

        if (session.matchesCurrent(presented.hash())) {
            RefreshToken next = RefreshToken.generate(session.getId());
            session.rotate(next.hash(), now, refreshTtl());
            return result(user, session.getId(), next.value());
        }
        if (session.matchesRecentPrevious(presented.hash(), now)) {
            // Outra aba acabou de renovar: o navegador já recebeu o cookie novo.
            return result(user, session.getId(), null);
        }

        session.revoke(RevocationReason.TOKEN_REUSE, now);
        log.warn("Refresh token reuse detected: session {} of user {} revoked", session.getId(), user.getId());
        throw invalidRefreshToken();
    }

    /** Encerra a sessão do refresh token. Sem token ou com token inválido não faz nada (logout é idempotente). */
    @Transactional
    public void logout(String rawRefreshToken) {
        Instant now = clock.instant();
        RefreshToken.parse(rawRefreshToken)
                .flatMap(token -> sessions.findById(token.sessionId())
                        .filter(s -> s.matchesCurrent(token.hash()) || s.matchesRecentPrevious(token.hash(), now)))
                .ifPresent(session -> session.revoke(RevocationReason.LOGOUT, now));
    }

    /** "Sair de todos os dispositivos". */
    @Transactional
    public void logoutAll(CurrentUser me) {
        revokeAllSessions(me.id(), RevocationReason.LOGOUT_ALL);
    }

    /** Derruba todas as sessões do usuário (ex.: senha alterada, perfil alterado, conta desativada). */
    @Transactional
    public void revokeAllSessions(UUID userId, RevocationReason reason) {
        Instant now = clock.instant();
        sessions.findByUserIdAndRevokedAtIsNull(userId).forEach(session -> session.revoke(reason, now));
    }

    /**
     * Troca da própria senha. A senha atual é conferida como no login: as falhas contam para o bloqueio, para quem
     * tiver só o token não descobrir a senha por tentativa. As outras sessões caem e a atual continua.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public void changePassword(CurrentUser me, String currentPassword, String newPassword) {
        Instant now = clock.instant();
        User user = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        if (user.isLocked(now)) {
            throw BusinessException.tooManyRequests("ACCOUNT_LOCKED",
                    "Muitas tentativas sem sucesso. Tente novamente em alguns minutos.");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            if (user.registerFailedLogin(now, maxFailedLogins, lockDuration)) {
                log.warn("User {} locked after {} wrong current passwords", user.getId(), maxFailedLogins);
            }
            throw BusinessException.unprocessable("INVALID_CURRENT_PASSWORD", "A senha atual está incorreta.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw BusinessException.unprocessable("SAME_PASSWORD", "A nova senha precisa ser diferente da atual.");
        }

        user.changePassword(passwordEncoder.encode(newPassword));
        sessions.findByUserIdAndRevokedAtIsNull(user.getId()).stream()
                .filter(session -> !session.getId().equals(me.sessionId()))
                .forEach(session -> session.revoke(RevocationReason.PASSWORD_CHANGED, now));
        log.info("User {} changed the password (other sessions ended)", user.getId());
    }

    @Transactional(readOnly = true)
    public User me(CurrentUser me) {
        return users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
    }

    private AuthResult result(User user, UUID sessionId, String refreshToken) {
        CurrentUser current = new CurrentUser(user.getId(), user.getEmail(), user.getName(), user.getRole(), sessionId);
        return new AuthResult(jwtService.generateToken(current), jwtService.getExpirationInMillis() / 1000,
                refreshToken, user);
    }

    private Duration refreshTtl() {
        return Duration.ofMillis(jwtService.getRefreshExpirationInMillis());
    }

    private static BusinessException invalidCredentials() {
        return BusinessException.unauthorized("INVALID_CREDENTIALS", "E-mail ou senha inválidos.");
    }

    private static BusinessException invalidRefreshToken() {
        return BusinessException.unauthorized("INVALID_REFRESH_TOKEN", "Sessão expirada. Entre novamente.");
    }
}
