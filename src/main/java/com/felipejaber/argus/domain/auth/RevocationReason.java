package com.felipejaber.argus.domain.auth;

/** Por que uma sessão foi encerrada. */
public enum RevocationReason {
    LOGOUT,
    LOGOUT_ALL,
    PASSWORD_CHANGED,
    ROLE_CHANGED,
    USER_DEACTIVATED,
    /** Um refresh token antigo foi reapresentado: possível roubo, a sessão inteira cai. */
    TOKEN_REUSE
}
