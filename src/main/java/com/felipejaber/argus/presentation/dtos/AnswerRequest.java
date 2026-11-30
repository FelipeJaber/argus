package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.agent.TicketDecision;

/**
 * Resposta do revisor ao ticket. Ao vetar, a explicação é obrigatória e {@code allowResubmission} diz se o dono
 * pode editar e reenviar. Ressalvas são opcionais nas duas decisões.
 */
public record AnswerRequest(
        @NotNull(message = "Escolha validar ou vetar.") TicketDecision decision,
        @Size(max = 1000) String explanation,
        @Size(max = 1000) String reservations,
        Boolean allowResubmission
) {
}
