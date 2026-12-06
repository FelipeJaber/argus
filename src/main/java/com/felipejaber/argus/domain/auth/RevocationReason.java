package com.felipejaber.argus.domain.auth;

/** Por que uma sessão foi encerrada. */
public enum RevocationReason {
    LOGOUT,
    LOGOUT_ALL,
    /** A própria pessoa encerrou a sessão na tela de configurações (ex.: um computador esquecido logado). */
    ENDED_BY_USER,
    PASSWORD_CHANGED,
    ROLE_CHANGED,
    USER_DEACTIVATED,
    /** Um refresh token antigo foi reapresentado: possível roubo, a sessão inteira cai. */
    TOKEN_REUSE
}
