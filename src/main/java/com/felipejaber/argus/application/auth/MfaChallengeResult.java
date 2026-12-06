package com.felipejaber.argus.application.auth;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.application.auth.LoginCodeSender.Delivery;

/** Senha certa e MFA ligado: o código foi enviado e o login termina em {@code /login/verify}. */
public record MfaChallengeResult(UUID challengeId, String sentTo, Instant expiresAt, Delivery delivery)
        implements LoginOutcome {
}
