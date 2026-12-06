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
import com.felipejaber.argus.domain.review.ReviewableAsset;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Agente de IA cuja liberação um usuário solicita. As instruções vêm sempre de um arquivo Markdown (.md): sem a
 * documentação mínima não há curadoria. Cada envio abre um ticket de revisão; só com parecer favorável o agente
 * fica liberado para todos.
 */
@Getter
@Entity
@Table(name = "agents")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agent extends ReviewableAsset {

    public static final int MAX_INSTRUCTIONS = 20_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Department department;

    /** Conteúdo do arquivo .md com as instruções do agente (prompt). */
    @Column(nullable = false, length = MAX_INSTRUCTIONS)
    private String instructions;

    /** Nome do arquivo .md enviado (ex.: suporte-ti.md). */
    @Column(name = "instructions_file_name", nullable = false, length = 160)
    private String instructionsFileName;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "model_id", nullable = false)
    private AiModel model;

    public Agent(String name, String description, Department department, String instructions,
            String instructionsFileName, AiModel model, User owner) {
        super(owner);
        apply(name, description, department, instructions, instructionsFileName, model);
    }

    /** Edição de um agente vetado (só se o revisor permitiu): volta para revisão com um novo ticket. */
    public void resubmit(String name, String description, Department department, String instructions,
            String instructionsFileName, AiModel model) {
        reopenForReview("AGENT_NOT_EDITABLE",
                "Este agente não pode ser editado: só agentes vetados com nova revisão permitida.");
        apply(name, description, department, instructions, instructionsFileName, model);
    }

    private void apply(String name, String description, Department department, String instructions,
            String instructionsFileName, AiModel model) {
        requireMarkdownTitle(instructions);
        this.name = name.trim();
        this.description = description.trim();
        this.department = Objects.requireNonNull(department);
        this.instructions = instructions.strip();
        this.instructionsFileName = instructionsFileName.trim();
        this.model = Objects.requireNonNull(model);
    }

    /** Documentação mínima: o arquivo precisa ter ao menos um título em Markdown (ex.: "# Suporte de TI"). */
    private static void requireMarkdownTitle(String instructions) {
        boolean hasTitle = instructions != null && instructions.lines().anyMatch(line -> line.matches("#{1,6}\\s+\\S.*"));
        if (!hasTitle) {
            throw BusinessException.unprocessable("INSTRUCTIONS_WITHOUT_TITLE",
                    "O arquivo .md precisa ter pelo menos um título (ex.: # Nome do agente). Use o modelo de arquivo.");
        }
    }
}
