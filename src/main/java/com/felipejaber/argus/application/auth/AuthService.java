package com.felipejaber.argus.application.auth;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.auth.AuthSession;
import com.felipejaber.argus.domain.auth.LoginChallenge;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.config.security.JwtService;
import com.felipejaber.argus.infra.persistence.AuthSessionRepository;
import com.felipejaber.argus.infra.persistence.LoginChallengeRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.SessionResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * Login, segundo fator (MFA), renovação e encerramento de sessões.
 *
 * <ul>
 *   <li><b>MFA</b>: com {@code argus.security.mfa.enabled}, a senha certa só gera um código de 6 dígitos enviado
 *       por e-mail; a sessão abre quando o código é conferido em {@link #verifyCode}.</li>
 *   <li><b>Access token</b>: JWT curto ligado a uma sessão ({@code sid}).</li>
 *   <li><b>Sessão</b>: uma linha por login; revogá-la invalida o access token na hora.</li>
 *   <li><b>Refresh token</b>: opaco, trocado a cada uso; reapresentar um token antigo derruba a sessão.</li>
 *   <li><b>Sessões abertas</b>: a pessoa vê as próprias nas configurações e pode encerrar qualquer uma.</li>
 * </ul>
 *
 * Senha errada, código errado e senha atual errada (na troca de senha) contam para o mesmo bloqueio da conta.
 */
@Slf4j
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")
            .withZone(ZoneId.of("America/Sao_Paulo"));

    private final UserRepository users;
    private final AuthSessionRepository sessions;
    private final LoginChallengeRepository challenges;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginCodeSender codeSender;
    private final AuditService audit;
    private final Clock clock;
    private final int maxFailedLogins;
    private final Duration lockDuration;
    private final boolean mfaEnabled;
    private final Duration codeValidity;
    private final int maxCodeAttempts;
    /** Hash usado quando o e-mail não existe, para o tempo de resposta não revelar quais contas existem. */
    private final String dummyHash;

    public AuthService(UserRepository users, AuthSessionRepository sessions, LoginChallengeRepository challenges,
            PasswordEncoder passwordEncoder, JwtService jwtService, LoginCodeSender codeSender, AuditService audit,
            Clock clock,
            @Value("${argus.security.max-failed-logins}") int maxFailedLogins,
            @Value("${argus.security.lock-minutes}") long lockMinutes,
            @Value("${argus.security.mfa.enabled:false}") boolean mfaEnabled,
            @Value("${argus.security.mfa.code-minutes:5}") long codeMinutes,
            @Value("${argus.security.mfa.max-attempts:5}") int maxCodeAttempts) {
        this.users = users;
        this.sessions = sessions;
        this.challenges = challenges;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.codeSender = codeSender;
        this.audit = audit;
        this.clock = clock;
        this.maxFailedLogins = maxFailedLogins;
        this.lockDuration = Duration.ofMinutes(lockMinutes);
        this.mfaEnabled = mfaEnabled;
        this.codeValidity = Duration.ofMinutes(codeMinutes);
        this.maxCodeAttempts = maxCodeAttempts;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Primeira etapa: confere a senha. Sem MFA, abre a sessão; com MFA, envia o código e devolve o desafio.
     * As falhas precisam ser gravadas mesmo com a exceção: por isso noRollbackFor.
     */
    @Transactional(noRollbackFor = BusinessException.class)
    public LoginOutcome login(String email, String password, String userAgent, String ipAddress) {
        Instant now = clock.instant();
        User user = users.findByEmail(User.normalizeEmail(email)).orElse(null);

        if (user == null || !user.isActive()) {
            passwordEncoder.matches(password, dummyHash);
            throw invalidCredentials();
        }
        if (user.isLocked(now)) {
            throw accountLocked();
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            registerFailure(user, now, ipAddress, "Senha incorreta no login.");
            throw invalidCredentials();
        }

        if (!mfaEnabled) {
            return startSession(user, now, userAgent, ipAddress);
        }
        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        LoginChallenge challenge = challenges.save(new LoginChallenge(UUID.randomUUID(), user, code, now,
                now.plus(codeValidity)));
        LoginCodeSender.Delivery delivery = codeSender.send(user, code, codeValidity);
        log.info("Login code sent to user {} (challenge {})", user.getId(), challenge.getId());
        return new MfaChallengeResult(challenge.getId(), maskEmail(user.getEmail()), challenge.getExpiresAt(),
                delivery);
    }

    /** Segunda etapa (MFA): confere o código. Certo, abre a sessão; esgotadas as tentativas, é preciso entrar de novo. */
    @Transactional(noRollbackFor = BusinessException.class)
    public AuthResult verifyCode(UUID challengeId, String code, String userAgent, String ipAddress) {
        Instant now = clock.instant();
        LoginChallenge challenge = challenges.findWithUserById(challengeId)
                .filter(c -> c.isUsable(now))
                .orElseThrow(AuthService::codeExpired);
        User user = challenge.getUser();
        if (!user.isActive()) {
            throw codeExpired();
        }
        if (user.isLocked(now)) {
            throw accountLocked();
        }
        if (!challenge.verify(code, maxCodeAttempts, now)) {
            audit.record(AuditAction.MFA_FAILED, null, "Não identificado", "Conta " + user.getEmail(),
                    "Código de acesso incorreto (tentativa %d de %d).".formatted(challenge.getAttempts(),
                            maxCodeAttempts), ipAddress);
            registerFailure(user, now, ipAddress, null);
            if (user.isLocked(now)) {
                throw accountLocked();
            }
            if (!challenge.isUsable(now)) {
                throw BusinessException.unauthorized("MFA_CODE_EXPIRED",
                        "Código incorreto e as tentativas acabaram. Entre novamente para receber outro código.");
            }
            throw BusinessException.unauthorized("INVALID_MFA_CODE", "Código incorreto. Confira o e-mail e tente de novo.");
        }
        return startSession(user, now, userAgent, ipAddress);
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

    /** Sessões abertas da própria conta: a atual primeiro, depois as usadas mais recentemente. */
    @Transactional(readOnly = true)
    public List<SessionResponse> activeSessions(CurrentUser me) {
        return sessions.findByUserIdAndRevokedAtIsNullAndExpiresAtAfter(me.id(), clock.instant()).stream()
                .map(session -> SessionResponse.from(session, me.sessionId()))
                .sorted(Comparator.comparing(SessionResponse::current).reversed()
                        .thenComparing(SessionResponse::lastActiveAt, Comparator.reverseOrder()))
                .toList();
    }

    /**
     * Encerra uma sessão da própria conta (ex.: um computador esquecido logado): o access token dela deixa de valer na
     * hora. Sessões de outras pessoas, encerradas ou vencidas respondem como não encontradas.
     *
     * @return se era a sessão atual (aí quem chamou também saiu)
     */
    @Transactional
    public boolean endSession(CurrentUser me, UUID sessionId, String ipAddress) {
        Instant now = clock.instant();
        AuthSession session = sessions.findWithUserById(sessionId)
                .filter(s -> s.getUser().getId().equals(me.id()) && s.isActive(now))
                .orElseThrow(() -> BusinessException.notFound("Sessão"));
        session.revoke(RevocationReason.ENDED_BY_USER, now);
        boolean current = session.getId().equals(me.sessionId());
        audit.record(AuditAction.SESSION_ENDED, me.id(), me.name(), "Conta " + me.email(),
                (current ? "Encerrou a sessão atual nas configurações (iniciada em %s)."
                        : "Encerrou nas configurações uma sessão aberta em %s.")
                        .formatted(DATE_TIME.format(session.getCreatedAt())), ipAddress);
        log.info("User {} ended session {}", me.id(), session.getId());
        return current;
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
            throw accountLocked();
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            registerFailure(user, now, null, "Senha atual incorreta na troca de senha.");
            throw BusinessException.unprocessable("INVALID_CURRENT_PASSWORD", "A senha atual está incorreta.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw BusinessException.unprocessable("SAME_PASSWORD", "A nova senha precisa ser diferente da atual.");
        }

        user.changePassword(passwordEncoder.encode(newPassword));
        sessions.findByUserIdAndRevokedAtIsNull(user.getId()).stream()
                .filter(session -> !session.getId().equals(me.sessionId()))
                .forEach(session -> session.revoke(RevocationReason.PASSWORD_CHANGED, now));
        audit.record(AuditAction.PASSWORD_CHANGED, me, "Conta " + user.getEmail(),
                "Senha trocada nas configurações; as outras sessões foram encerradas.");
        log.info("User {} changed the password (other sessions ended)", user.getId());
    }

    @Transactional(readOnly = true)
    public User me(CurrentUser me) {
        return users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
    }

    private AuthResult startSession(User user, Instant now, String userAgent, String ipAddress) {
        user.registerSuccessfulLogin(now);
        UUID sessionId = UUID.randomUUID();
        RefreshToken refreshToken = RefreshToken.generate(sessionId);
        sessions.save(new AuthSession(sessionId, user, refreshToken.hash(), now, refreshTtl(), userAgent, ipAddress));
        audit.record(AuditAction.LOGIN_SUCCEEDED, user, "Conta " + user.getEmail(),
                mfaEnabled ? "Entrou com senha e código de acesso (MFA)." : "Entrou com senha.", ipAddress);
        log.info("User {} logged in (session {})", user.getId(), sessionId);
        return result(user, sessionId, refreshToken.value());
    }

    /** Conta a falha para o bloqueio e registra na auditoria ({@code details} nulo = já registrado). */
    private void registerFailure(User user, Instant now, String ipAddress, String details) {
        if (details != null) {
            audit.record(AuditAction.LOGIN_FAILED, null, "Não identificado", "Conta " + user.getEmail(), details,
                    ipAddress);
        }
        if (user.registerFailedLogin(now, maxFailedLogins, lockDuration)) {
            audit.record(AuditAction.ACCOUNT_LOCKED, null, "Argus", "Conta " + user.getEmail(),
                    "Bloqueada por %d min após %d tentativas sem sucesso.".formatted(lockDuration.toMinutes(),
                            maxFailedLogins), ipAddress);
            log.warn("User {} locked after {} failed attempts", user.getId(), maxFailedLogins);
        }
    }

    private AuthResult result(User user, UUID sessionId, String refreshToken) {
        CurrentUser current = new CurrentUser(user.getId(), user.getEmail(), user.getName(), user.getRole(), sessionId);
        return new AuthResult(jwtService.generateToken(current), jwtService.getExpirationInMillis() / 1000,
                refreshToken, user);
    }

    private Duration refreshTtl() {
        return Duration.ofMillis(jwtService.getRefreshExpirationInMillis());
    }

    /** "marya@empresa.exemplo" → "ma***@empresa.exemplo": a tela confirma para onde foi sem expor o endereço. */
    static String maskEmail(String email) {
        int at = email.indexOf('@');
        String local = email.substring(0, at);
        return local.substring(0, Math.min(2, local.length())) + "***" + email.substring(at);
    }

    private static BusinessException invalidCredentials() {
        return BusinessException.unauthorized("INVALID_CREDENTIALS", "E-mail ou senha inválidos.");
    }

    private static BusinessException accountLocked() {
        return BusinessException.tooManyRequests("ACCOUNT_LOCKED",
                "Muitas tentativas sem sucesso. Tente novamente em alguns minutos.");
    }

    private static BusinessException codeExpired() {
        return BusinessException.unauthorized("MFA_CODE_EXPIRED", "O código expirou. Entre novamente para receber outro.");
    }

    private static BusinessException invalidRefreshToken() {
        return BusinessException.unauthorized("INVALID_REFRESH_TOKEN", "Sessão expirada. Entre novamente.");
    }
}
