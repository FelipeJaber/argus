package com.felipejaber.argus.application.agent;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.application.review.SlaPolicy;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.agent.Agent;
import com.felipejaber.argus.domain.aimodel.AiModel;
import com.felipejaber.argus.domain.audit.AuditAction;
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
import com.felipejaber.argus.presentation.dtos.AgentResponse.TicketSummary;

import lombok.RequiredArgsConstructor;

/**
 * O usuário solicita a liberação do agente (abre um ticket com prazo de SLA) e, se o revisor permitir após um veto,
 * edita e reenvia. Cada solicitação e cada resposta ficam no histórico do agente e na trilha de auditoria.
 */
@Service
@RequiredArgsConstructor
public class AgentService {

    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final AiModelRepository models;
    private final UserRepository users;
    private final AuditService audit;
    private final SlaPolicy sla;
    private final Clock clock;

    /** Revisor vê todos; usuário vê os próprios e os liberados. Mais recentes primeiro (pela última solicitação). */
    @Transactional(readOnly = true)
    public List<AgentResponse> list(CurrentUser me) {
        List<Agent> visible = me.role() == Role.REVIEWER ? agents.findAllWithDetails() : agents.findVisibleTo(me.id());
        Map<UUID, ReviewTicket> last = lastTickets(visible.stream().map(Agent::getId).toList());
        Instant now = clock.instant();
        return visible.stream()
                .map(a -> AgentResponse.from(a, last.get(a.getId()), now))
                .sorted(Comparator.comparing((AgentResponse a) -> a.lastTicket() == null ? a.createdAt()
                        : a.lastTicket().openedAt(), Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    @Transactional(readOnly = true)
    public AgentResponse get(UUID id, CurrentUser me) {
        Agent agent = findVisible(id, me);
        return AgentResponse.from(agent, lastTickets(List.of(id)).get(id), clock.instant());
    }

    /** Trilha do agente: cada solicitação, quem respondeu, a decisão e as datas, da primeira à última. */
    @Transactional(readOnly = true)
    public List<TicketSummary> history(UUID id, CurrentUser me) {
        findVisible(id, me);
        Instant now = clock.instant();
        return tickets.findByAgentIdOrderByIdAsc(id).stream().map(t -> TicketSummary.from(t, now)).toList();
    }

    /** Solicitação de liberação: o agente fica em revisão e abre um ticket para os revisores. */
    @Transactional
    public AgentResponse create(AgentRequest request, CurrentUser me) {
        User owner = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        AiModel model = model(request);
        Agent agent = agents.save(new Agent(request.name(), request.description(), request.department(),
                request.instructions(), request.instructionsFileName(), model, owner));
        ReviewTicket ticket = openTicket(agent);
        audit.record(AuditAction.AGENT_SUBMITTED, me, "Agente " + agent.getName(),
                "Ticket #%d aberto. Arquivo %s, modelo %s (%s).".formatted(ticket.getId(),
                        agent.getInstructionsFileName(), model.getName(), model.getSite()));
        return AgentResponse.from(agent, ticket, clock.instant());
    }

    /** Edição de um agente vetado com nova revisão permitida: abre um novo ticket. */
    @Transactional
    public AgentResponse resubmit(UUID id, AgentRequest request, CurrentUser me) {
        Agent agent = find(id);
        if (!agent.isOwnedBy(me.id())) {
            throw BusinessException.notFound("Agente");
        }
        agent.resubmit(request.name(), request.description(), request.department(), request.instructions(),
                request.instructionsFileName(), model(request));
        ReviewTicket ticket = openTicket(agent);
        audit.record(AuditAction.AGENT_RESUBMITTED, me, "Agente " + agent.getName(),
                "Editado após o veto. Ticket #%d aberto.".formatted(ticket.getId()));
        return AgentResponse.from(agent, ticket, clock.instant());
    }

    private ReviewTicket openTicket(Agent agent) {
        return tickets.save(new ReviewTicket(agent, clock.instant(), sla.duration()));
    }

    private Agent find(UUID id) {
        return agents.findWithDetailsById(id).orElseThrow(() -> BusinessException.notFound("Agente"));
    }

    private Agent findVisible(UUID id, CurrentUser me) {
        Agent agent = find(id);
        boolean visible = me.role() == Role.REVIEWER || agent.isOwnedBy(me.id()) || agent.isApproved();
        if (!visible) {
            throw BusinessException.notFound("Agente");
        }
        return agent;
    }

    /** Só modelos homologados (os cadastrados no catálogo) podem ser usados nos agentes. */
    private AiModel model(AgentRequest request) {
        return models.findById(request.modelId()).orElseThrow(() -> BusinessException.unprocessable(
                "MODEL_NOT_HOMOLOGATED", "Escolha um dos modelos homologados pela empresa."));
    }

    private Map<UUID, ReviewTicket> lastTickets(List<UUID> agentIds) {
        Map<UUID, ReviewTicket> last = new HashMap<>();
        if (!agentIds.isEmpty()) {
            tickets.findByAgentIdInOrderByIdDesc(agentIds).forEach(t -> last.putIfAbsent(t.getAgent().getId(), t));
        }
        return last;
    }
}
