package com.felipejaber.argus.presentation.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Proposta (ou reenvio) de um site/modelo de IA. */
public record AiModelRequest(
        @NotBlank @Size(max = 80) String site,
        @NotBlank @Size(max = 120) String name,
        @Size(max = 255) @Pattern(regexp = "^$|https?://\\S+", message = "Informe um endereço começando com http:// ou https://")
        String url,
        @NotBlank(message = "Conte para que a área vai usar este modelo.") @Size(max = 500) String description
) {
}
