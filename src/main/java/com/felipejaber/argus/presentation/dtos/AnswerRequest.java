package com.felipejaber.argus.presentation.dtos;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.TicketDecision;

/**
 * Resposta do revisor ao ticket. Ao vetar, {@code reasons} (motivos do NIST AI RMF, pelo menos um) e a explicação
 * são obrigatórios, e {@code allowResubmission} diz se o dono pode editar e reenviar. Ressalvas são opcionais nas
 * duas decisões; os motivos são ignorados ao validar.
 */
public record AnswerRequest(
        @NotNull(message = "Escolha validar ou vetar.") TicketDecision decision,
        List<ReviewReason> reasons,
        @Size(max = 1000) String explanation,
        @Size(max = 1000) String reservations,
        Boolean allowResubmission
) {
}
