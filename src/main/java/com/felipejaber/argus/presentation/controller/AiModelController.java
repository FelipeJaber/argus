package com.felipejaber.argus.presentation.controller;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.aimodel.AiModelService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.presentation.dtos.AiModelRequest;
import com.felipejaber.argus.presentation.dtos.AiModelResponse;

import lombok.RequiredArgsConstructor;

/**
 * Modelos homologados. Todos consultam; só a governança (revisor) registra o resultado do fluxo corporativo de
 * homologação e retira modelos da lista. Usuários não pedem modelos novos pelo Argus.
 */
@RestController
@RequestMapping("/api/models/v1")
@PreAuthorize("hasAnyRole('USER', 'REVIEWER')")
@RequiredArgsConstructor
public class AiModelController {

    private final AiModelService service;

    @GetMapping
    public List<AiModelResponse> list() {
        return service.list();
    }

    @PostMapping
    @PreAuthorize("hasRole('REVIEWER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AiModelResponse register(@Valid @RequestBody AiModelRequest request,
            @AuthenticationPrincipal CurrentUser me) {
        return service.register(request, me);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('REVIEWER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        service.delete(id, me);
    }
}
