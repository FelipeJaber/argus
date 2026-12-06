package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.application.auth.LoginCodeSender.Delivery;
import com.felipejaber.argus.application.auth.MfaChallengeResult;

/**
 * Senha certa com MFA ligado: ainda sem tokens. O código foi para {@code sentTo} (e-mail mascarado) e o login
 * termina em {@code POST /api/auth/v1/login/verify} com o {@code challengeId} e o código.
 */
public record MfaChallengeResponse(boolean mfaRequired, UUID challengeId, String sentTo, Instant expiresAt,
        Delivery delivery) {

    public static MfaChallengeResponse from(MfaChallengeResult result) {
        return new MfaChallengeResponse(true, result.challengeId(), result.sentTo(), result.expiresAt(),
                result.delivery());
    }
}
