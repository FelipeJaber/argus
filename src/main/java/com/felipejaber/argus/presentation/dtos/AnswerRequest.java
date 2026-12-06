package com.felipejaber.argus.presentation.dtos;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.TicketDecision;

/**
 * Resposta do revisor ao ticket. {@code opinion} é o parecer (justificativa), obrigatório no veto. {@code conditions}
 * só vale no favorável com condicionantes, e nele é obrigatório. No veto, {@code reasons} (NIST AI RMF, pelo menos
 * um) e {@code allowResubmission} dizem o motivo e se o dono pode editar e reenviar.
 */
public record AnswerRequest(
        @NotNull(message = "Escolha a decisão.") TicketDecision decision,
        List<ReviewReason> reasons,
        @Size(max = 1000) String opinion,
        @Size(max = 1000) String conditions,
        Boolean allowResubmission
) {
}
