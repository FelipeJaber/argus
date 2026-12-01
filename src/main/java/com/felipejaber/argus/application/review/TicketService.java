package com.felipejaber.argus.application.review;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.review.AssetType;
import com.felipejaber.argus.domain.review.ReviewTicket;
import com.felipejaber.argus.domain.review.TicketDecision;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.AnswerRequest;
import com.felipejaber.argus.presentation.dtos.TicketResponse;

import lombok.RequiredArgsConstructor;

/** Tickets de revisão de agentes e de sites/modelos: o revisor responde como validado (liberado) ou vetado. */
@Service
@RequiredArgsConstructor
public class TicketService {

    private final ReviewTicketRepository tickets;
    private final UserRepository users;
    private final Clock clock;

    /** Revisor vê todos os tickets do tipo; usuário, só os dos próprios envios. */
    @Transactional(readOnly = true)
    public List<TicketResponse> list(AssetType type, boolean open, CurrentUser me) {
        return tickets.search(type, open, me.role() == Role.REVIEWER ? null : me.id()).stream()
                .map(TicketResponse::from)
                .toList();
    }

    @Transactional
    public TicketResponse answer(Long id, AnswerRequest request, CurrentUser me) {
        ReviewTicket ticket = tickets.findWithDetailsById(id).orElseThrow(() -> BusinessException.notFound("Ticket"));
        User reviewer = users.findById(me.id()).orElseThrow(() -> BusinessException.notFound("Usuário"));
        if (request.decision() == TicketDecision.VALIDATED) {
            ticket.validate(reviewer, request.explanation(), request.reservations(), clock.instant());
        } else {
            ticket.veto(reviewer, request.reasons(), request.explanation(), request.reservations(),
                    Boolean.TRUE.equals(request.allowResubmission()), clock.instant());
        }
        return TicketResponse.from(ticket);
    }
}
