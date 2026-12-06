package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.presentation.dtos.AgentResponse.Person;

/** Modelo homologado, com quem registrou e quantos agentes o usam. */
public record AiModelResponse(
        UUID id,
        String site,
        String name,
        String url,
        String description,
        String reference,
        Person registeredBy,
        Instant createdAt,
        long agents
) {
    public static AiModelResponse from(AiModel m, long agents) {
        return new AiModelResponse(m.getId(), m.getSite(), m.getName(), m.getUrl(), m.getDescription(),
                m.getReference(), Person.of(m.getRegisteredBy()), m.getCreatedAt(), agents);
    }
}
