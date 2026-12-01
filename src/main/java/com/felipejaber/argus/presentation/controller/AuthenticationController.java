package com.felipejaber.argus.presentation.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.auth.AuthResult;
import com.felipejaber.argus.application.auth.AuthService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.presentation.dtos.AuthRequest;
import com.felipejaber.argus.presentation.dtos.AuthenticatedUserResponse;
import com.felipejaber.argus.presentation.dtos.PasswordChangeRequest;
import com.felipejaber.argus.presentation.dtos.UserResponse;
import com.felipejaber.argus.presentation.handler.GlobalExceptionHandler;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth/v1")
@RequiredArgsConstructor
public class AuthenticationController {

    private final AuthService authService;
    private final RefreshTokenCookie refreshCookie;

    /** Access token no corpo + refresh token em cookie HttpOnly. */
    @PostMapping("/login")
    public ResponseEntity<AuthenticatedUserResponse> login(@Valid @RequestBody AuthRequest request,
            HttpServletRequest http) {
        AuthResult result = authService.login(request.email(), request.password(),
                http.getHeader(HttpHeaders.USER_AGENT), http.getRemoteAddr());
        return respond(result);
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
