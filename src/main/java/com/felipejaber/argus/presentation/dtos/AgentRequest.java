package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.agent.Agent;

public record AgentRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 500) String description,
        @NotBlank @Size(max = Agent.MAX_INSTRUCTIONS, message = "As instruções podem ter até 20.000 caracteres.")
        String instructions,
        @NotNull(message = "Escolha o modelo de IA.") UUID modelId
) {
}
