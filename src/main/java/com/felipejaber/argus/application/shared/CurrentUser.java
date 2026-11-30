package com.felipejaber.argus.application.shared;

import java.util.UUID;

import com.felipejaber.argus.domain.user.Role;

/**
 * Quem está fazendo a requisição (vem do access token; use com {@code @AuthenticationPrincipal CurrentUser}).
 * {@code sessionId} liga o token à sessão no banco: revogar a sessão invalida o token na hora.
 */
public record CurrentUser(UUID id, String email, String name, Role role, UUID sessionId) {
}
