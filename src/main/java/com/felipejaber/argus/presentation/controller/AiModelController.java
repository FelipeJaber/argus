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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.application.aimodel.AiModelService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.presentation.dtos.AiModelRequest;
import com.felipejaber.argus.presentation.dtos.AiModelResponse;

import lombok.RequiredArgsConstructor;

/** Sites/modelos de IA: o usuário propõe (abre um ticket) e reenvia se permitido; o revisor remove. */
@RestController
@RequestMapping("/api/models/v1")
@PreAuthorize("hasAnyRole('USER', 'REVIEWER')")
@RequiredArgsConstructor
public class AiModelController {

    private final AiModelService service;

    @GetMapping
    public List<AiModelResponse> list(@AuthenticationPrincipal CurrentUser me) {
        return service.list(me);
    }

    @PostMapping
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AiModelResponse create(@Valid @RequestBody AiModelRequest request, @AuthenticationPrincipal CurrentUser me) {
        return service.create(request, me);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('USER')")
    public AiModelResponse resubmit(@PathVariable UUID id, @Valid @RequestBody AiModelRequest request,
            @AuthenticationPrincipal CurrentUser me) {
        return service.resubmit(id, request, me);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('REVIEWER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(id);
    }
}
