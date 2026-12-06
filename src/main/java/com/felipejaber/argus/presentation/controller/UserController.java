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

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.application.user.UserAdminService;
import com.felipejaber.argus.presentation.dtos.UserRequest;
import com.felipejaber.argus.presentation.dtos.UserResponse;

import lombok.RequiredArgsConstructor;

/** Cadastros de acesso, só para o administrador: listar, criar, encerrar, reativar e excluir quem nunca entrou. */
@RestController
@RequestMapping("/api/users/v1")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class UserController {

    private final UserAdminService service;

    @GetMapping
    public List<UserResponse> list() {
        return service.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody UserRequest request, @AuthenticationPrincipal CurrentUser me) {
        return service.create(request, me);
    }

    @PostMapping("/{id}/deactivate")
    public UserResponse deactivate(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        return service.deactivate(id, me);
    }

    @PostMapping("/{id}/activate")
    public UserResponse activate(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        return service.activate(id, me);
    }

    /** Saneamento: exclui de vez um cadastro que nunca entrou e não tem histórico (os outros são encerrados). */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @AuthenticationPrincipal CurrentUser me) {
        service.delete(id, me);
    }
}
