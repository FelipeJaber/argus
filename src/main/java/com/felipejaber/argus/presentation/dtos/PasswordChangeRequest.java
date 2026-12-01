package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.NotBlank;

import com.felipejaber.argus.presentation.validation.StrongPassword;

/** Troca da própria senha: a atual confirma que é a pessoa (e não só quem pegou o token). */
public record PasswordChangeRequest(
        @NotBlank(message = "Informe a senha atual.") String currentPassword,
        @StrongPassword String newPassword
) {
    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=***, newPassword=***]";
    }
}
