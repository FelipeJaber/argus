package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.domain.auth.AuthSession;

/** Uma sessão aberta da própria conta, para a pessoa reconhecer o dispositivo e encerrar o que não for dela. */
public record SessionResponse(
        UUID id,
        String userAgent,
        String ipAddress,
        Instant startedAt,
        Instant lastActiveAt,
        Instant expiresAt,
        boolean current
) {
    public static SessionResponse from(AuthSession session, UUID currentSessionId) {
        return new SessionResponse(session.getId(), session.getUserAgent(), session.getIpAddress(),
                session.getCreatedAt(), session.getLastActiveAt(), session.getExpiresAt(),
                session.getId().equals(currentSessionId));
    }
}
