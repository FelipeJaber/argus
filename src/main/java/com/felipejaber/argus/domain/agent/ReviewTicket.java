package com.felipejaber.argus.domain.agent;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Ticket de revisão: aberto a cada envio do agente (o número é sequencial, ex.: #12) e respondido por um revisor
 * como validado ou vetado. A resposta fica registrada mesmo depois de um novo envio (histórico).
 */
@Getter
@Entity
@Table(name = "review_tickets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "agent_id", nullable = false, updatable = false)
    private Agent agent;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    /** Nulo enquanto o ticket está aberto. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private TicketDecision decision;

    @Column(length = 1000)
    private String explanation;

    /** Ressalvas do revisor (opcionais): condições de uso ou pontos de atenção. */
    @Column(length = 1000)
    private String reservations;

    @Column(name = "allow_resubmission", nullable = false)
    private boolean allowResubmission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    private User reviewer;

    @Column(name = "answered_at")
    private Instant answeredAt;

    public ReviewTicket(Agent agent, Instant openedAt) {
        this.agent = Objects.requireNonNull(agent);
        this.openedAt = Objects.requireNonNull(openedAt);
    }

    public boolean isOpen() {
        return decision == null;
    }

    /** Validado: o agente fica liberado para todos. Explicação e ressalvas são opcionais. */
    public void validate(User reviewer, String explanation, String reservations, Instant now) {
        answer(TicketDecision.VALIDATED, reviewer, explanation, reservations, false, now);
        agent.markValidated();
    }

    /** Vetado: explicação obrigatória; o revisor decide se o dono pode editar e reenviar. */
    public void veto(User reviewer, String explanation, String reservations, boolean allowResubmission, Instant now) {
        if (explanation == null || explanation.isBlank()) {
            throw BusinessException.unprocessable("EXPLANATION_REQUIRED", "Explique por que o agente foi vetado.");
        }
        answer(TicketDecision.VETOED, reviewer, explanation, reservations, allowResubmission, now);
        agent.markVetoed(allowResubmission);
    }

    private void answer(TicketDecision decision, User reviewer, String explanation, String reservations,
            boolean allowResubmission, Instant now) {
        if (!isOpen()) {
            throw BusinessException.conflict("TICKET_ALREADY_ANSWERED", "Este ticket já foi respondido.");
        }
        this.decision = decision;
        this.reviewer = Objects.requireNonNull(reviewer);
        this.explanation = blankToNull(explanation);
        this.reservations = blankToNull(reservations);
        this.allowResubmission = allowResubmission;
        this.answeredAt = now;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
