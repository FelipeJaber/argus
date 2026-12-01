package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.felipejaber.argus.domain.agent.Agent;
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
        String instructions,
        AiModelSummary model,
        Person owner,
        ReviewStatus status,
        boolean resubmissionAllowed,
        TicketSummary lastTicket,
        Instant updatedAt
) {
    public record Person(UUID id, String name) {
        public static Person of(User user) {
            return user == null ? null : new Person(user.getId(), user.getName());
        }
    }

    public record TicketSummary(Long id, TicketDecision decision, List<ReviewReason> reasons, String explanation,
            String reservations, boolean allowResubmission, Person reviewer, Instant openedAt, Instant answeredAt) {

        public static TicketSummary from(ReviewTicket t) {
            return t == null ? null : new TicketSummary(t.getId(), t.getDecision(), t.getReasons(),
                    t.getExplanation(), t.getReservations(), t.isAllowResubmission(), Person.of(t.getReviewer()),
                    t.getOpenedAt(), t.getAnsweredAt());
        }
    }

    public static AgentResponse from(Agent a, ReviewTicket lastTicket) {
        return new AgentResponse(a.getId(), a.getName(), a.getDescription(), a.getInstructions(),
                AiModelSummary.from(a.getModel()), Person.of(a.getOwner()), a.getStatus(), a.isResubmissionAllowed(),
                TicketSummary.from(lastTicket), a.getUpdatedAt());
    }
}
