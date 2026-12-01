package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.felipejaber.argus.domain.user.Role;

/**
 * Novo cadastro, feito pelo administrador. A senha inicial é passada para a pessoa por um canal seguro; o limite
 * de 72 caracteres é o do BCrypt.
 */
public record UserRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Email @Size(max = 160) String email,
        @NotNull(message = "Escolha o perfil.") Role role,
        @NotBlank
        @Size(min = 8, max = 72, message = "A senha precisa ter de 8 a 72 caracteres.")
        @Pattern(regexp = "^(?=.*\\p{L})(?=.*\\d).*$", message = "A senha precisa ter letras e números.")
        String password
) {
    @Override
    public String toString() {
        return "UserRequest[name=" + name + ", email=" + email + ", role=" + role + ", password=***]";
    }
}
