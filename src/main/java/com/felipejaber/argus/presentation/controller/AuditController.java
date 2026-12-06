package com.felipejaber.argus.presentation.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.domain.audit.AuditAction.Category;
import com.felipejaber.argus.presentation.dtos.AuditEventResponse;
import com.felipejaber.argus.presentation.dtos.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * Trilha de auditoria (só o administrador: inclui logins, IPs e dados das contas), mais recentes primeiro, 50 por
 * página.
 * {@code ?category=ACCESS|USERS|AGENTS|MODELS}, {@code ?q=} busca em quem, alvo e detalhes, {@code ?page=0}.
 */
@RestController
@RequestMapping("/api/audit/v1")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService service;

    @GetMapping
    public PageResponse<AuditEventResponse> search(@RequestParam(required = false) Category category,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page) {
        return service.search(category, q, page);
    }
}
