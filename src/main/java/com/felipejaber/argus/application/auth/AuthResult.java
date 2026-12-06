package com.felipejaber.argus.application.auth;

import com.felipejaber.argus.domain.user.User;

/**
 * Resultado de login/refresh. {@code refreshToken} é nulo quando não houve rotação (o navegador já tem o cookie
 * mais novo, renovado por outra aba).
 */
public record AuthResult(String accessToken, long expiresInSeconds, String refreshToken, User user)
        implements LoginOutcome {

    @Override
    public String toString() {
        return "AuthResult[user=" + user.getId() + ", accessToken=***, refreshToken=***]";
    }
}
