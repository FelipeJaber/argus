package com.felipejaber.argus.application.aimodel;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AiModelRequest;
import com.felipejaber.argus.presentation.dtos.AiModelResponse;

import lombok.RequiredArgsConstructor;

/**
 * Curadoria dos sites/modelos de IA: o usuário propõe (abre um ticket), o revisor valida ou veta e só os validados
 * podem ser usados nos agentes. Se o revisor permitir após um veto, o usuário edita e reenvia.
 */
@Service
@RequiredArgsConstructor
public class AiModelService {

    private final AiModelRepository models;
    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final UserRepository users;
    private final Clock clock;

    /** Revisor vê todos; usuário vê as próprias propostas e os liberados. */
    @Transactional(readOnly = true)
    public List<AiModelResponse> list(CurrentUser me) {
        List<AiModel> visible = me.role() == Role.REVIEWER ? models.findAllByOrderBySiteAscNameAsc()
                : models.findVisibleTo(me.id());
        Map<UUID, ReviewTicket> last = lastTickets(visible.stream().map(AiModel::getId).toList());
        return visible.stream().map(m -> AiModelResponse.from(m, last.get(m.getId()))).toList();
    }

    /** Proposta de um site/modelo: fica em revisão e abre um ticket para os revisores. */
    @Transactional
    public AiModelResponse create(AiModelRequest request, CurrentUser me) {
        if (models.existsBySiteIgnoreCaseAndNameIgnoreCase(request.site().trim(), request.name().trim())) {
            throw alreadyExists();
        }
        User owner = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        AiModel model = models.save(new AiModel(request.site(), request.name(), request.url(), request.description(),
                owner));
        ReviewTicket ticket = tickets.save(ReviewTicket.forModel(model, clock.instant()));
        return AiModelResponse.from(model, ticket);
    }

    /** Edição de uma proposta vetada com nova revisão permitida: abre um novo ticket. */
    @Transactional
    public AiModelResponse resubmit(UUID id, AiModelRequest request, CurrentUser me) {
        AiModel model = models.findWithOwnerById(id)
                .filter(m -> m.isOwnedBy(me.id()))
                .orElseThrow(() -> BusinessException.notFound("Modelo"));
        // Antes de alterar a entidade: a consulta faria o Hibernate gravar a alteração e bater na chave única.
        if (models.existsBySiteIgnoreCaseAndNameIgnoreCaseAndIdNot(request.site().trim(), request.name().trim(), id)) {
            throw alreadyExists();
        }
        model.resubmit(request.site(), request.name(), request.url(), request.description());
        ReviewTicket ticket = tickets.save(ReviewTicket.forModel(model, clock.instant()));
        return AiModelResponse.from(model, ticket);
    }

    /** Remove o site/modelo e o histórico de tickets dele; modelos usados por agentes não podem ser removidos. */
    @Transactional
    public void delete(UUID id) {
        AiModel model = models.findById(id).orElseThrow(() -> BusinessException.notFound("Modelo"));
        if (agents.existsByModelId(id)) {
            throw BusinessException.conflict("MODEL_IN_USE", "Há agentes usando este modelo. Ele não pode ser removido.");
        }
        tickets.deleteByModelId(id);
        models.delete(model);
    }

    private static BusinessException alreadyExists() {
        return BusinessException.conflict("MODEL_ALREADY_EXISTS", "Este modelo já está cadastrado para este site.");
    }

    private Map<UUID, ReviewTicket> lastTickets(List<UUID> modelIds) {
        Map<UUID, ReviewTicket> last = new HashMap<>();
        if (!modelIds.isEmpty()) {
            tickets.findByModelIdInOrderByIdDesc(modelIds).forEach(t -> last.putIfAbsent(t.getModel().getId(), t));
        }
        return last;
    }
}
