package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import com.felipejaber.argus.domain.aimodel.AiModel;

public record AiModelResponse(UUID id, String site, String name, String url) {

    public static AiModelResponse from(AiModel model) {
        return new AiModelResponse(model.getId(), model.getSite(), model.getName(), model.getUrl());
    }
}
