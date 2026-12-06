package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.agent.Department;

/**
 * Solicitação (ou reenvio) de liberação de um agente. As instruções são o conteúdo do arquivo .md anexado, que é
 * obrigatório; {@code modelId} precisa ser de um modelo homologado.
 */
public record AgentRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 500) String description,
        @NotNull(message = "Escolha o departamento.") Department department,
        @NotBlank(message = "Anexe o arquivo .md com as instruções do agente.")
        @Size(max = Agent.MAX_INSTRUCTIONS, message = "O arquivo .md pode ter até 20.000 caracteres.")
        String instructions,
        @NotBlank(message = "Anexe o arquivo .md com as instruções do agente.")
        @Size(max = 160, message = "O nome do arquivo pode ter até 160 caracteres.")
        @Pattern(regexp = "(?i)^$|^[^/\\\\]+\\.md$", message = "O arquivo de instruções precisa ser .md (Markdown).")
        String instructionsFileName,
        @NotNull(message = "Escolha o modelo de IA.") UUID modelId
) {
}
