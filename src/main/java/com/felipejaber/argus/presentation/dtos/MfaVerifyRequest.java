package com.felipejaber.argus.presentation.dtos;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record MfaVerifyRequest(
        @NotNull(message = "Entre novamente para receber um código.") UUID challengeId,
        @NotNull(message = "Informe o código de 6 dígitos.")
        @Pattern(regexp = "^ *[0-9]{6} *$", message = "O código tem 6 dígitos.") String code
) {
}
