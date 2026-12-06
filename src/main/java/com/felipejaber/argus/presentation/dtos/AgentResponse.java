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
import com.felipejaber.argus.domain.user.User;

/** Agente com o último ticket (a resposta mais recente do revisor, se houver). */
public record AgentResponse(
        UUID id,
        String name,
        String description,
        Department department,
        String instructions,
        String instructionsFileName,
        AiModelSummary model,
        Person owner,
        ReviewStatus status,
        boolean resubmissionAllowed,
        TicketSummary lastTicket,
        Instant createdAt
) {
    public record Person(UUID id, String name) {
        public static Person of(User user) {
            return user == null ? null : new Person(user.getId(), user.getName());
        }
    }

    /** Uma solicitação e a resposta dela; {@code slaBreached}: respondida (ou ainda aberta) depois do prazo. */
    public record TicketSummary(Long id, TicketDecision decision, List<ReviewReason> reasons, String opinion,
            String conditions, boolean allowResubmission, Person reviewer, Instant openedAt, Instant dueAt,
            Instant answeredAt, boolean slaBreached) {

        public static TicketSummary from(ReviewTicket t, Instant now) {
            return t == null ? null : new TicketSummary(t.getId(), t.getDecision(), t.getReasons(), t.getOpinion(),
                    t.getConditions(), t.isAllowResubmission(), Person.of(t.getReviewer()), t.getOpenedAt(),
                    t.getDueAt(), t.getAnsweredAt(), t.isSlaBreached(now));
        }
    }

    public static AgentResponse from(Agent a, ReviewTicket lastTicket, Instant now) {
        return new AgentResponse(a.getId(), a.getName(), a.getDescription(), a.getDepartment(), a.getInstructions(),
                a.getInstructionsFileName(), AiModelSummary.from(a.getModel()), Person.of(a.getOwner()),
                a.getStatus(), a.isResubmissionAllowed(), TicketSummary.from(lastTicket, now), a.getCreatedAt());
    }
}
