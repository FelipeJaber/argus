package com.felipejaber.argus.infra.config.security.auth;

import java.util.Collection;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;

import com.felipejaber.argus.application.shared.CurrentUser;

public class JwtAuthenticationToken extends AbstractAuthenticationToken {

    private final CurrentUser principal;
    private final String rawToken;

    // === Para token não autenticado ===
    public JwtAuthenticationToken(String rawToken) {
        super((Collection<? extends GrantedAuthority>) null);
        this.principal = null;
        this.rawToken = rawToken;
        setAuthenticated(false);
    }

    // === Para token autenticado ===
    public JwtAuthenticationToken(CurrentUser principal, Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.rawToken = null;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return rawToken;
    }

    @Override
    public Object getPrincipal() {
        return principal;
    }
}
