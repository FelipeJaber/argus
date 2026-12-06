package com.felipejaber.argus.application.aimodel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AiModelRequest;
import com.felipejaber.argus.presentation.dtos.AiModelResponse;

import lombok.RequiredArgsConstructor;

/**
 * Catálogo de modelos homologados. Usuários não pedem modelos novos pelo Argus: a contratação ou POC segue o fluxo
 * corporativo (arquitetura, segurança e orçamento) e a governança registra aqui o modelo homologado.
 */
@Service
@RequiredArgsConstructor
public class AiModelService {

    private final AiModelRepository models;
    private final AgentRepository agents;
    private final UserRepository users;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<AiModelResponse> list() {
        Map<UUID, Long> usage = new HashMap<>();
        agents.countByModel().forEach(row -> usage.put((UUID) row[0], (Long) row[1]));
        return models.findAllByOrderBySiteAscNameAsc().stream()
                .map(m -> AiModelResponse.from(m, usage.getOrDefault(m.getId(), 0L)))
                .toList();
    }

    /** Registra um modelo que passou pelo fluxo corporativo de homologação. */
    @Transactional
    public AiModelResponse register(AiModelRequest request, CurrentUser me) {
        if (models.existsBySiteIgnoreCaseAndNameIgnoreCase(request.site().trim(), request.name().trim())) {
            throw BusinessException.conflict("MODEL_ALREADY_EXISTS", "Este modelo já está homologado para este provedor.");
        }
        User registeredBy = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        AiModel model = models.save(new AiModel(request.site(), request.name(), request.url(), request.description(),
                request.reference(), registeredBy));
        audit.record(AuditAction.MODEL_REGISTERED, me, "Modelo %s (%s)".formatted(model.getName(), model.getSite()),
                model.getReference() == null ? "Homologado." : "Homologado por " + model.getReference() + ".");
        return AiModelResponse.from(model, 0);
    }

    /** Retira o modelo da lista; modelos usados por agentes não podem ser retirados. */
    @Transactional
    public void delete(UUID id, CurrentUser me) {
        AiModel model = models.findById(id).orElseThrow(() -> BusinessException.notFound("Modelo"));
        if (agents.existsByModelId(id)) {
            throw BusinessException.conflict("MODEL_IN_USE", "Há agentes usando este modelo. Ele não pode ser retirado.");
        }
        models.delete(model);
        audit.record(AuditAction.MODEL_REMOVED, me, "Modelo %s (%s)".formatted(model.getName(), model.getSite()),
                "Retirado da lista de homologados.");
    }
}
