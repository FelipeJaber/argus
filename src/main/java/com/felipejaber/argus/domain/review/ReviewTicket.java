package com.felipejaber.argus.domain.review;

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
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Ticket de revisão: aberto a cada envio de um agente ou proposta de site/modelo (o número é sequencial, ex.: #12)
 * e respondido por um revisor como validado ou vetado. A resposta fica registrada mesmo depois de um novo envio.
 */
@Getter
@Entity
@Table(name = "review_tickets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "asset_type", nullable = false, length = 10, updatable = false)
    private AssetType type;

    /** Preenchido nos tickets de agente. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id", updatable = false)
    private Agent agent;

    /** Preenchido nos tickets de site/modelo. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "model_id", updatable = false)
    private AiModel model;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    /** Nulo enquanto o ticket está aberto. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private TicketDecision decision;

    /** Motivos do veto (NIST AI RMF); vazio nos tickets validados ou abertos. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "review_ticket_reasons", joinColumns = @JoinColumn(name = "ticket_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, length = 30)
    private Set<ReviewReason> reasons = new LinkedHashSet<>();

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

    private ReviewTicket(AssetType type, Agent agent, AiModel model, Instant openedAt) {
        this.type = type;
        this.agent = agent;
        this.model = model;
        this.openedAt = Objects.requireNonNull(openedAt);
    }

    public static ReviewTicket forAgent(Agent agent, Instant openedAt) {
        return new ReviewTicket(AssetType.AGENT, Objects.requireNonNull(agent), null, openedAt);
    }

    public static ReviewTicket forModel(AiModel model, Instant openedAt) {
        return new ReviewTicket(AssetType.MODEL, null, Objects.requireNonNull(model), openedAt);
    }

    /** O agente ou o site/modelo em revisão. */
    public ReviewableAsset asset() {
        return type == AssetType.AGENT ? agent : model;
    }

    public boolean isOpen() {
        return decision == null;
    }

    /** Motivos na ordem do NIST AI RMF (a ordem do enum); substitui o getter do Lombok. */
    public List<ReviewReason> getReasons() {
        return reasons.isEmpty() ? List.of() : List.copyOf(EnumSet.copyOf(reasons));
    }

    /** Validado: o ativo fica liberado para todos. Explicação e ressalvas são opcionais. */
    public void validate(User reviewer, String explanation, String reservations, Instant now) {
        answer(TicketDecision.VALIDATED, reviewer, explanation, reservations, false, now);
        asset().markValidated();
    }

    /**
     * Vetado: pelo menos um motivo (NIST AI RMF) e a explicação são obrigatórios; o revisor decide se o dono pode
     * editar e reenviar.
     */
    public void veto(User reviewer, Collection<ReviewReason> reasons, String explanation, String reservations,
            boolean allowResubmission, Instant now) {
        if (reasons == null || reasons.isEmpty()) {
            throw BusinessException.unprocessable("REASON_REQUIRED", "Marque pelo menos um motivo do veto.");
        }
        if (explanation == null || explanation.isBlank()) {
            throw BusinessException.unprocessable("EXPLANATION_REQUIRED", "Explique o motivo do veto.");
        }
        answer(TicketDecision.VETOED, reviewer, explanation, reservations, allowResubmission, now);
        this.reasons.addAll(reasons);
        asset().markVetoed(allowResubmission);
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
