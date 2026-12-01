package com.felipejaber.argus.application.agent;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AgentRequest;
import com.felipejaber.argus.presentation.dtos.AgentResponse;

import lombok.RequiredArgsConstructor;

/** Usuário envia o agente (abre um ticket) e, se o revisor permitir após um veto, edita e reenvia. */
@Service
@RequiredArgsConstructor
public class AgentService {

    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final AiModelRepository models;
    private final UserRepository users;
    private final Clock clock;

    /** Revisor vê todos; usuário vê os próprios e os liberados. */
    @Transactional(readOnly = true)
    public List<AgentResponse> list(CurrentUser me) {
        List<Agent> visible = me.role() == Role.REVIEWER ? agents.findAllByOrderByUpdatedAtDesc()
                : agents.findVisibleTo(me.id());
        Map<UUID, ReviewTicket> last = lastTickets(visible.stream().map(Agent::getId).toList());
        return visible.stream().map(a -> AgentResponse.from(a, last.get(a.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public AgentResponse get(UUID id, CurrentUser me) {
        Agent agent = find(id);
        boolean visible = me.role() == Role.REVIEWER || agent.isOwnedBy(me.id()) || agent.isValidated();
        if (!visible) {
            throw BusinessException.notFound("Agente");
        }
        return AgentResponse.from(agent, lastTickets(List.of(id)).get(id));
    }

    /** Envio do agente: fica em revisão e abre um ticket para os revisores. */
    @Transactional
    public AgentResponse create(AgentRequest request, CurrentUser me) {
        User owner = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        Agent agent = agents.save(new Agent(request.name(), request.description(), request.instructions(),
                model(request), owner));
        ReviewTicket ticket = tickets.save(ReviewTicket.forAgent(agent, clock.instant()));
        return AgentResponse.from(agent, ticket);
    }

    /** Edição de um agente vetado com nova revisão permitida: abre um novo ticket. */
    @Transactional
    public AgentResponse resubmit(UUID id, AgentRequest request, CurrentUser me) {
        Agent agent = find(id);
        if (!agent.isOwnedBy(me.id())) {
            throw BusinessException.notFound("Agente");
        }
        agent.resubmit(request.name(), request.description(), request.instructions(), model(request));
        ReviewTicket ticket = tickets.save(ReviewTicket.forAgent(agent, clock.instant()));
        return AgentResponse.from(agent, ticket);
    }

    private Agent find(UUID id) {
        return agents.findWithDetailsById(id).orElseThrow(() -> BusinessException.notFound("Agente"));
    }

    /** Só modelos validados na curadoria podem ser usados nos agentes. */
    private AiModel model(AgentRequest request) {
        AiModel model = models.findById(request.modelId())
                .orElseThrow(() -> BusinessException.unprocessable("MODEL_NOT_FOUND", "Modelo de IA não encontrado."));
        if (!model.isValidated()) {
            throw BusinessException.unprocessable("MODEL_NOT_AVAILABLE",
                    "Este modelo ainda não foi liberado na curadoria de sites e modelos.");
        }
        return model;
    }

    private Map<UUID, ReviewTicket> lastTickets(List<UUID> agentIds) {
        Map<UUID, ReviewTicket> last = new HashMap<>();
        if (!agentIds.isEmpty()) {
            tickets.findByAgentIdInOrderByIdDesc(agentIds).forEach(t -> last.putIfAbsent(t.getAgent().getId(), t));
        }
        return last;
    }
}
