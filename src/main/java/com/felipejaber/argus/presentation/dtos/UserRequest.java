package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.presentation.validation.StrongPassword;

/** Novo cadastro, feito pelo administrador. A senha inicial é passada para a pessoa por um canal seguro. */
public record UserRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email @Size(max = 160) String email,
        @NotNull(message = "Escolha o perfil.") Role role,
        @StrongPassword String password
) {
    @Override
    public String toString() {
        return "UserRequest[name=" + name + ", email=" + email + ", role=" + role + ", password=***]";
    }
}
