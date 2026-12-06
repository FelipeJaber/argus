package com.felipejaber.argus.application.auth;

/** Resultado da senha conferida: a sessão já aberta ({@link AuthResult}) ou o pedido do código do MFA. */
public sealed interface LoginOutcome permits AuthResult, MfaChallengeResult {
}
