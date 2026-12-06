package com.felipejaber.argus.presentation.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.agent.AgentService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.presentation.dtos.AgentRequest;
import com.felipejaber.argus.presentation.dtos.AgentResponse;
import com.felipejaber.argus.presentation.dtos.AgentResponse.TicketSummary;

import lombok.RequiredArgsConstructor;

/**
 * Agentes: o usuário solicita a liberação (abre um ticket) e, se permitido após um veto, edita e reenvia. Cada
 * agente tem o histórico das solicitações e respostas.
 */
@RestController
@RequestMapping("/api/agents/v1")
@PreAuthorize("hasAnyRole('USER', 'REVIEWER')")
@RequiredArgsConstructor
public class AgentController {

    private final AgentService service;

    /** Revisor: todos. Usuário: os próprios e os liberados. */
    @GetMapping
    public List<AgentResponse> list(@AuthenticationPrincipal CurrentUser me) {
        return service.list(me);
    }

    @GetMapping("/{id}")
    public AgentResponse get(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        return service.get(id, me);
    }

    /** Trilha do agente: as solicitações, quem respondeu, a decisão e as datas (da primeira à última). */
    @GetMapping("/{id}/history")
    public List<TicketSummary> history(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        return service.history(id, me);
    }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AgentResponse create(@Valid @RequestBody AgentRequest request, @AuthenticationPrincipal CurrentUser me) {
        return service.create(request, me);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('USER')")
    public AgentResponse resubmit(@PathVariable UUID id, @Valid @RequestBody AgentRequest request,
            @AuthenticationPrincipal CurrentUser me) {
        return service.resubmit(id, request, me);
    }
}
