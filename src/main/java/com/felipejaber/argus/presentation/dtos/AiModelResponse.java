package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.review.ReviewStatus;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;
import com.felipejaber.argus.presentation.dtos.AgentResponse.TicketSummary;

/** Site/modelo de IA com a situação na curadoria e o último ticket (a resposta mais recente do revisor). */
public record AiModelResponse(
        UUID id,
        String site,
        String name,
        String url,
        String description,
        Person owner,
        ReviewStatus status,
        boolean resubmissionAllowed,
        TicketSummary lastTicket
) {
    public static AiModelResponse from(AiModel m, ReviewTicket lastTicket) {
        return new AiModelResponse(m.getId(), m.getSite(), m.getName(), m.getUrl(), m.getDescription(),
                Person.of(m.getOwner()), m.getStatus(), m.isResubmissionAllowed(), TicketSummary.from(lastTicket));
    }
}
