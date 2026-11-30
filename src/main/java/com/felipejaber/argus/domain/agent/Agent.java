package com.felipejaber.argus.domain.agent;

import java.util.Objects;
import java.util.UUID;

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

import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.shared.BaseEntity;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Agente de IA enviado por um usuário. Cada envio abre um {@link ReviewTicket}; só depois de validado pelo revisor
 * o agente fica liberado para todos.
 */
@Getter
@Entity
@Table(name = "agents")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agent extends BaseEntity {

    public static final int MAX_INSTRUCTIONS = 20_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 500)
    private String description;

    /** Instruções do agente (prompt), em texto ou Markdown. */
    @Column(nullable = false, length = MAX_INSTRUCTIONS)
    private String instructions;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "model_id", nullable = false)
    private AiModel model;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AgentStatus status;

    /** Definido pelo revisor ao vetar: o dono pode editar e enviar para nova revisão? */
    @Column(name = "resubmission_allowed", nullable = false)
    private boolean resubmissionAllowed;

    public Agent(String name, String description, String instructions, AiModel model, User owner) {
        apply(name, description, instructions, model);
        this.owner = Objects.requireNonNull(owner);
        this.status = AgentStatus.IN_REVIEW;
    }

    /** Edição de um agente vetado (só se o revisor permitiu): volta para revisão com um novo ticket. */
    public void resubmit(String name, String description, String instructions, AiModel model) {
        if (status != AgentStatus.VETOED || !resubmissionAllowed) {
            throw BusinessException.conflict("AGENT_NOT_EDITABLE",
                    "Este agente não pode ser editado: só agentes vetados com nova revisão permitida.");
        }
        apply(name, description, instructions, model);
        this.status = AgentStatus.IN_REVIEW;
        this.resubmissionAllowed = false;
    }

    public boolean isOwnedBy(UUID userId) {
        return owner.getId().equals(userId);
    }

    void markValidated() {
        this.status = AgentStatus.VALIDATED;
        this.resubmissionAllowed = false;
    }

    void markVetoed(boolean allowResubmission) {
        this.status = AgentStatus.VETOED;
        this.resubmissionAllowed = allowResubmission;
    }

    private void apply(String name, String description, String instructions, AiModel model) {
        this.name = name.trim();
        this.description = description.trim();
        this.instructions = instructions.strip();
        this.model = Objects.requireNonNull(model);
    }
}
