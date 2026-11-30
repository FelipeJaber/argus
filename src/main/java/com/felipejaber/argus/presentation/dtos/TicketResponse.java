package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.agent.AgentStatus;
import com.felipejaber.argus.domain.agent.ReviewTicket;
import com.felipejaber.argus.domain.agent.TicketDecision;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;

/** Ticket de revisão com os dados do agente enviado (o revisor decide olhando as instruções). */
public record TicketResponse(
        Long id,
        TicketDecision decision,
        String explanation,
        String reservations,
        boolean allowResubmission,
        Person reviewer,
        Instant openedAt,
        Instant answeredAt,
        AgentInfo agent
) {
    public record AgentInfo(UUID id, String name, String description, String instructions, AiModelResponse model,
            Person owner, AgentStatus status) {

        static AgentInfo from(Agent a) {
            return new AgentInfo(a.getId(), a.getName(), a.getDescription(), a.getInstructions(),
                    AiModelResponse.from(a.getModel()), Person.of(a.getOwner()), a.getStatus());
        }
    }

    public static TicketResponse from(ReviewTicket t) {
        return new TicketResponse(t.getId(), t.getDecision(), t.getExplanation(), t.getReservations(),
                t.isAllowResubmission(), Person.of(t.getReviewer()), t.getOpenedAt(), t.getAnsweredAt(),
                AgentInfo.from(t.getAgent()));
    }
}
