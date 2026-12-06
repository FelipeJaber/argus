package com.felipejaber.argus.presentation.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.auth.AuthResult;
import com.felipejaber.argus.application.auth.AuthService;
import com.felipejaber.argus.application.auth.LoginOutcome;
import com.felipejaber.argus.application.auth.MfaChallengeResult;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.presentation.dtos.AuthRequest;
import com.felipejaber.argus.presentation.dtos.AuthenticatedUserResponse;
import com.felipejaber.argus.presentation.dtos.MfaChallengeResponse;
import com.felipejaber.argus.presentation.dtos.MfaVerifyRequest;
import com.felipejaber.argus.presentation.dtos.PasswordChangeRequest;
import com.felipejaber.argus.presentation.dtos.SessionResponse;
import com.felipejaber.argus.presentation.dtos.UserResponse;
import com.felipejaber.argus.presentation.handler.GlobalExceptionHandler;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth/v1")
@RequiredArgsConstructor
public class AuthenticationController {

    private final AuthService authService;
    private final RefreshTokenCookie refreshCookie;

    /**
     * Primeira etapa: e-mail e senha. Sem MFA, já devolve o access token no corpo + refresh token em cookie
     * HttpOnly. Com MFA, envia o código por e-mail e devolve {@code mfaRequired: true} com o {@code challengeId}.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody AuthRequest request, HttpServletRequest http) {
        LoginOutcome outcome = authService.login(request.email(), request.password(),
                http.getHeader(HttpHeaders.USER_AGENT), http.getRemoteAddr());
        return switch (outcome) {
            case AuthResult result -> respond(result);
            case MfaChallengeResult challenge -> ResponseEntity.ok(MfaChallengeResponse.from(challenge));
        };
    }

    /** Segunda etapa (MFA): o código de 6 dígitos enviado por e-mail. Certo, abre a sessão como no login. */
    @PostMapping("/login/verify")
    public ResponseEntity<AuthenticatedUserResponse> verify(@Valid @RequestBody MfaVerifyRequest request,
            HttpServletRequest http) {
        return respond(authService.verifyCode(request.challengeId(), request.code(),
                http.getHeader(HttpHeaders.USER_AGENT), http.getRemoteAddr()));
    }

    /** Usa o cookie do refresh token: troca o token (rotação) e emite um novo access token. */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@CookieValue(name = RefreshTokenCookie.NAME, required = false) String token) {
        try {
            if (token == null || token.isBlank()) {
                throw BusinessException.unauthorized("INVALID_REFRESH_TOKEN", "Sessão expirada. Entre novamente.");
            }
            return respond(authService.refresh(token));
        } catch (BusinessException e) {
            // Refresh recusado: além do erro, apaga o cookie que não vale mais.
            return ResponseEntity.status(401)
                    .header(HttpHeaders.SET_COOKIE, refreshCookie.clear())
                    .body(GlobalExceptionHandler.problem(401, e.getCode(), e.getMessage()));
        }
    }

    /** Encerra a sessão do cookie. O access token dela deixa de valer na hora. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = RefreshTokenCookie.NAME, required = false) String token) {
        authService.logout(token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear()).build();
    }

    /** Sair de todos os dispositivos (todas as sessões do usuário). */
    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal CurrentUser me) {
        authService.logoutAll(me);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, refreshCookie.clear()).build();
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal CurrentUser me) {
        return UserResponse.from(authService.me(me));
    }

    /** Troca da própria senha (qualquer perfil). A sessão atual continua; as outras são encerradas. */
    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request,
            @AuthenticationPrincipal CurrentUser me) {
        authService.changePassword(me, request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    /** Sessões abertas da própria conta: dispositivo (navegador), IP, início e última atividade. */
    @GetMapping("/sessions")
    public List<SessionResponse> sessions(@AuthenticationPrincipal CurrentUser me) {
        return authService.activeSessions(me);
    }

    /** Encerra uma sessão da própria conta. Se for a atual, também apaga o cookie (equivale a sair). */
    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> endSession(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me,
            HttpServletRequest http) {
        boolean current = authService.endSession(me, id, http.getRemoteAddr());
        ResponseEntity.HeadersBuilder<?> response = ResponseEntity.noContent();
        if (current) {
            response.header(HttpHeaders.SET_COOKIE, refreshCookie.clear());
        }
        return response.build();
    }

    private ResponseEntity<AuthenticatedUserResponse> respond(AuthResult result) {
        AuthenticatedUserResponse body = new AuthenticatedUserResponse(result.accessToken(), "Bearer",
                result.expiresInSeconds(), UserResponse.from(result.user()));
        ResponseEntity.BodyBuilder response = ResponseEntity.ok();
        if (result.refreshToken() != null) {
            response.header(HttpHeaders.SET_COOKIE, refreshCookie.create(result.refreshToken()));
        }
        return response.body(body);
    }
}
