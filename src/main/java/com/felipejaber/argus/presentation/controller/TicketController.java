package com.felipejaber.argus.presentation.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.agent.TicketService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.presentation.dtos.AnswerRequest;
import com.felipejaber.argus.presentation.dtos.TicketResponse;

import lombok.RequiredArgsConstructor;

/** Tickets de revisão. {@code ?status=open} (padrão) ou {@code ?status=answered}. */
@RestController
@RequestMapping("/api/tickets/v1")
@RequiredArgsConstructor
public class TicketController {

    private final TicketService service;

    @GetMapping
    public List<TicketResponse> list(@RequestParam(defaultValue = "open") String status,
            @AuthenticationPrincipal CurrentUser me) {
        return service.list(!"answered".equalsIgnoreCase(status), me);
    }

    @PostMapping("/{id}/answer")
    @PreAuthorize("hasRole('REVIEWER')")
    public TicketResponse answer(@PathVariable Long id, @Valid @RequestBody AnswerRequest request,
            @AuthenticationPrincipal CurrentUser me) {
        return service.answer(id, request, me);
    }
}
