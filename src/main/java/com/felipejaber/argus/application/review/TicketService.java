package com.felipejaber.argus.application.review;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AnswerRequest;
import com.felipejaber.argus.presentation.dtos.TicketResponse;

import lombok.RequiredArgsConstructor;

/**
 * Tickets de revisão dos agentes: o revisor dá o parecer como favorável, favorável com condicionantes ou vetado.
 * A resposta entra na trilha de auditoria.
 */
@Service
@RequiredArgsConstructor
public class TicketService {

    private final ReviewTicketRepository tickets;
    private final UserRepository users;
    private final AuditService audit;
    private final Clock clock;

    /** Revisor vê todos os tickets; usuário, só os das próprias solicitações. */
    @Transactional(readOnly = true)
    public List<TicketResponse> list(boolean open, CurrentUser me) {
        Instant now = clock.instant();
        return tickets.search(open, me.role() == Role.REVIEWER ? null : me.id()).stream()
                .map(t -> TicketResponse.from(t, now))
                .toList();
    }

    @Transactional
    public TicketResponse answer(Long id, AnswerRequest request, CurrentUser me) {
        ReviewTicket ticket = tickets.findWithDetailsById(id).orElseThrow(() -> BusinessException.notFound("Ticket"));
        User reviewer = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        Instant now = clock.instant();
        AuditAction action = switch (request.decision()) {
            case APPROVED -> {
                ticket.approve(reviewer, request.opinion(), now);
                yield AuditAction.TICKET_APPROVED;
            }
            case APPROVED_WITH_CONDITIONS -> {
                ticket.approveWithConditions(reviewer, request.opinion(), request.conditions(), now);
                yield AuditAction.TICKET_APPROVED_WITH_CONDITIONS;
            }
            case VETOED -> {
                ticket.veto(reviewer, request.reasons(), request.opinion(),
                        Boolean.TRUE.equals(request.allowResubmission()), now);
                yield AuditAction.TICKET_VETOED;
            }
        };
        audit.record(action, me, "Ticket #%d · Agente %s".formatted(ticket.getId(), ticket.getAgent().getName()),
                details(ticket));
        return TicketResponse.from(ticket, now);
    }

    private static String details(ReviewTicket t) {
        StringBuilder text = new StringBuilder(t.isSlaBreached(t.getAnsweredAt()) ? "Respondido fora do SLA. " : "");
        if (!t.getReasons().isEmpty()) {
            text.append("Motivos: ").append(t.getReasons()).append(". ");
        }
        if (t.getConditions() != null) {
            text.append("Condicionantes: ").append(t.getConditions()).append(' ');
        }
        if (t.getOpinion() != null) {
            text.append("Parecer: ").append(t.getOpinion());
        }
        return text.toString().strip();
    }
}
