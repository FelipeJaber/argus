package com.felipejaber.argus.domain.review;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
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

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Ticket de revisão: aberto a cada solicitação de liberação de um agente (o número é sequencial, ex.: #12), com
 * prazo de resposta (SLA) e respondido por um revisor como favorável, favorável com condicionantes ou vetado. A
 * resposta fica registrada mesmo depois de um novo envio: os tickets de um agente formam a trilha de auditoria dele.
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

    /** Prazo de resposta: a abertura mais o SLA vigente quando o ticket foi aberto. */
    @Column(name = "due_at", nullable = false, updatable = false)
    private Instant dueAt;

    /** Nulo enquanto o ticket está aberto. */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private TicketDecision decision;

    /** Motivos do veto (NIST AI RMF); vazio nos pareceres favoráveis e nos tickets abertos. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "review_ticket_reasons", joinColumns = @JoinColumn(name = "ticket_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 30)
    private Set<ReviewReason> reasons = new LinkedHashSet<>();

    /** Parecer do revisor: a justificativa da decisão (obrigatória no veto). */
    @Column(length = 1000)
    private String opinion;

    /** Condicionantes de uso (só no favorável com condicionantes, e nele obrigatórias). */
    @Column(length = 1000)
    private String conditions;

    @Column(name = "allow_resubmission", nullable = false)
    private boolean allowResubmission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    private User reviewer;

    @Column(name = "answered_at")
    private Instant answeredAt;

    public ReviewTicket(Agent agent, Instant openedAt, Duration sla) {
        this.agent = Objects.requireNonNull(agent);
        this.openedAt = Objects.requireNonNull(openedAt);
        this.dueAt = openedAt.plus(sla);
    }

    public boolean isOpen() {
        return decision == null;
    }

    /** SLA estourado: respondido depois do prazo, ou ainda aberto com o prazo vencido. */
    public boolean isSlaBreached(Instant now) {
        return (isOpen() ? now : answeredAt).isAfter(dueAt);
    }

    /** Motivos na ordem do NIST AI RMF (a ordem do enum); substitui o getter do Lombok. */
    public List<ReviewReason> getReasons() {
        return reasons.isEmpty() ? List.of() : List.copyOf(EnumSet.copyOf(reasons));
    }

    /** Favorável: o agente fica liberado para todos. O parecer é opcional. */
    public void approve(User reviewer, String opinion, Instant now) {
        answer(TicketDecision.APPROVED, reviewer, opinion, null, false, now);
        agent.markApproved();
    }

    /** Favorável com condicionantes: liberado, e as condições de uso aparecem para todos junto com o agente. */
    public void approveWithConditions(User reviewer, String opinion, String conditions, Instant now) {
        if (conditions == null || conditions.isBlank()) {
            throw BusinessException.unprocessable("CONDITIONS_REQUIRED",
                    "Descreva as condicionantes: em que condições o agente pode ser usado.");
        }
        answer(TicketDecision.APPROVED_WITH_CONDITIONS, reviewer, opinion, conditions, false, now);
        agent.markApproved();
    }

    /**
     * Vetado: pelo menos um motivo (NIST AI RMF) e a justificativa são obrigatórios; o revisor decide se o dono pode
     * editar e reenviar.
     */
    public void veto(User reviewer, Collection<ReviewReason> reasons, String opinion, boolean allowResubmission,
            Instant now) {
        if (reasons == null || reasons.isEmpty()) {
            throw BusinessException.unprocessable("REASON_REQUIRED", "Marque pelo menos um motivo do veto.");
        }
        if (opinion == null || opinion.isBlank()) {
            throw BusinessException.unprocessable("OPINION_REQUIRED", "Escreva a justificativa do veto no parecer.");
        }
        answer(TicketDecision.VETOED, reviewer, opinion, null, allowResubmission, now);
        this.reasons.addAll(reasons);
        agent.markVetoed(allowResubmission);
    }

    private void answer(TicketDecision decision, User reviewer, String opinion, String conditions,
            boolean allowResubmission, Instant now) {
        if (!isOpen()) {
            throw BusinessException.conflict("TICKET_ALREADY_ANSWERED", "Este ticket já foi respondido.");
        }
        this.decision = decision;
        this.reviewer = Objects.requireNonNull(reviewer);
        this.opinion = blankToNull(opinion);
        this.conditions = blankToNull(conditions);
        this.allowResubmission = allowResubmission;
        this.answeredAt = now;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
