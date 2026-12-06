package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.agent.Department;
import com.felipejaber.argus.domain.review.ReviewReason;
import com.felipejaber.argus.domain.review.ReviewStatus;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.review.TicketDecision;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;

/** Ticket de revisão com o agente solicitado (o revisor decide olhando o arquivo .md de instruções). */
public record TicketResponse(
        Long id,
        TicketDecision decision,
        List<ReviewReason> reasons,
        String opinion,
        String conditions,
        boolean allowResubmission,
        Person reviewer,
        Instant openedAt,
        Instant dueAt,
        Instant answeredAt,
        boolean slaBreached,
        AgentInfo agent
) {
    public record AgentInfo(UUID id, String name, String description, Department department, String instructions,
            String instructionsFileName, AiModelSummary model, Person owner, ReviewStatus status) {

        static AgentInfo from(Agent a) {
            return new AgentInfo(a.getId(), a.getName(), a.getDescription(), a.getDepartment(), a.getInstructions(),
                    a.getInstructionsFileName(), AiModelSummary.from(a.getModel()), Person.of(a.getOwner()),
                    a.getStatus());
        }
    }

    public static TicketResponse from(ReviewTicket t, Instant now) {
        return new TicketResponse(t.getId(), t.getDecision(), t.getReasons(), t.getOpinion(), t.getConditions(),
                t.isAllowResubmission(), Person.of(t.getReviewer()), t.getOpenedAt(), t.getDueAt(),
                t.getAnsweredAt(), t.isSlaBreached(now), AgentInfo.from(t.getAgent()));
    }
}
