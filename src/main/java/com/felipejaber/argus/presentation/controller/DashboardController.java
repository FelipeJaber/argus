package com.felipejaber.argus.presentation.controller;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.dashboard.DashboardService;
import com.felipejaber.argus.domain.agent.Department;
import com.felipejaber.argus.presentation.dtos.DashboardResponse;

import lombok.RequiredArgsConstructor;

/**
 * Painel de observabilidade da curadoria (revisor e administrador). Filtros: {@code year} (padrão: o atual),
 * {@code month} (1 a 12), {@code reviewerId}, {@code department} e {@code status} (OPEN ou a decisão).
 */
@RestController
@RequestMapping("/api/dashboard/v1")
@PreAuthorize("hasAnyRole('REVIEWER', 'ADMIN')")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService service;

    @GetMapping
    public DashboardResponse get(@RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month, @RequestParam(required = false) UUID reviewerId,
            @RequestParam(required = false) Department department, @RequestParam(required = false) String status) {
        return service.build(year, month, reviewerId, department, status);
    }
}
