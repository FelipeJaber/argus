package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import com.felipejaber.argus.domain.aimodel.AiModel;

/** Referência ao modelo de IA usado por um agente. */
public record AiModelSummary(UUID id, String site, String name, String url) {

    public static AiModelSummary from(AiModel model) {
        return new AiModelSummary(model.getId(), model.getSite(), model.getName(), model.getUrl());
    }
}
