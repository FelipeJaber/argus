package com.felipejaber.argus.application.aimodel;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.presentation.dtos.AiModelRequest;
import com.felipejaber.argus.presentation.dtos.AiModelResponse;

import lombok.RequiredArgsConstructor;

/** Cadastro dos sites/modelos de IA que podem ser usados pelos agentes. */
@Service
@RequiredArgsConstructor
public class AiModelService {

    private final AiModelRepository models;
    private final AgentRepository agents;

    @Transactional(readOnly = true)
    public List<AiModelResponse> list() {
        return models.findAllByOrderBySiteAscNameAsc().stream().map(AiModelResponse::from).toList();
    }

    @Transactional
    public AiModelResponse create(AiModelRequest request) {
        if (models.existsBySiteIgnoreCaseAndNameIgnoreCase(request.site().trim(), request.name().trim())) {
            throw BusinessException.conflict("MODEL_ALREADY_EXISTS", "Este modelo já está cadastrado para este site.");
        }
        return AiModelResponse.from(models.save(new AiModel(request.site(), request.name(), request.url())));
    }

    @Transactional
    public void delete(UUID id) {
        AiModel model = models.findById(id).orElseThrow(() -> BusinessException.notFound("Modelo"));
        if (agents.existsByModelId(id)) {
            throw BusinessException.conflict("MODEL_IN_USE", "Há agentes usando este modelo. Ele não pode ser removido.");
        }
        models.delete(model);
    }
}
