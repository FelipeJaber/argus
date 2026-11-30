package com.felipejaber.argus.infra.config.security.auth;

import java.time.Clock;
import java.util.List;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.infra.config.security.InvalidTokenException;
import com.felipejaber.argus.infra.config.security.JwtService;
import com.felipejaber.argus.infra.persistence.AuthSessionRepository;

import lombok.RequiredArgsConstructor;

/**
 * Autentica o access token: assinatura e expiração (JwtService) e, além disso, se a sessão do claim {@code sid}
 * continua ativa no banco. Assim logout e "sair de todos os dispositivos" valem na hora, mesmo com o JWT válido.
 * A role vira a authority {@code ROLE_<ROLE>}.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationProvider implements AuthenticationProvider {

    private final JwtService jwtService;
    private final AuthSessionRepository sessions;
    private final Clock clock;

    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String token = String.valueOf(authentication.getCredentials());

        CurrentUser user;
        try {
            user = jwtService.verify(token);
        } catch (InvalidTokenException e) {
            throw new CredentialsExpiredException("Invalid or expired JWT token", e);
        }

        boolean sessionActive = sessions.findById(user.sessionId())
                .map(session -> session.isActive(clock.instant()))
                .orElse(false);
        if (!sessionActive) {
            throw new CredentialsExpiredException("Session is no longer active");
        }

        return new JwtAuthenticationToken(user, List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return JwtAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
