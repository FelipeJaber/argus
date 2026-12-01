package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.review.AssetType;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.ReviewStatus;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.review.TicketDecision;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;

/**
 * Ticket de revisão com os dados do que foi enviado: {@code agent} nos tickets de agente (o revisor decide olhando
 * as instruções) e {@code model} nos de site/modelo (decide pelo site e pelo uso pretendido).
 */
public record TicketResponse(
        Long id,
        AssetType type,
        TicketDecision decision,
        List<ReviewReason> reasons,
        String explanation,
        String reservations,
        boolean allowResubmission,
        Person reviewer,
        Instant openedAt,
        Instant answeredAt,
        AgentInfo agent,
        ModelInfo model
) {
    public record AgentInfo(UUID id, String name, String description, String instructions, AiModelSummary model,
            Person owner, ReviewStatus status) {

        static AgentInfo from(Agent a) {
            return a == null ? null : new AgentInfo(a.getId(), a.getName(), a.getDescription(), a.getInstructions(),
                    AiModelSummary.from(a.getModel()), Person.of(a.getOwner()), a.getStatus());
        }
    }

    public record ModelInfo(UUID id, String site, String name, String url, String description, Person owner,
            ReviewStatus status) {

        static ModelInfo from(AiModel m) {
            return m == null ? null : new ModelInfo(m.getId(), m.getSite(), m.getName(), m.getUrl(), m.getDescription(),
                    Person.of(m.getOwner()), m.getStatus());
        }
    }

    public static TicketResponse from(ReviewTicket t) {
        return new TicketResponse(t.getId(), t.getType(), t.getDecision(), t.getReasons(), t.getExplanation(),
                t.getReservations(),
                t.isAllowResubmission(), Person.of(t.getReviewer()), t.getOpenedAt(), t.getAnsweredAt(),
                AgentInfo.from(t.getAgent()), ModelInfo.from(t.getModel()));
    }
}
