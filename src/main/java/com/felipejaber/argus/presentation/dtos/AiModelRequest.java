package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Registro de um modelo homologado pelo fluxo corporativo (feito pela governança). */
public record AiModelRequest(
        @NotBlank @Size(max = 80) String site,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 255) @Pattern(regexp = "^$|https?://\\S+", message = "Informe um endereço começando com http:// ou https://")
        String url,
        @NotBlank(message = "Descreva o uso homologado.") @Size(max = 500) String description,
        @Size(max = 120) String reference
) {
}
