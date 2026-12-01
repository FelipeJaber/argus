package com.felipejaber.argus.domain.user;

/**
 * Perfis de acesso. Viram authorities {@code ROLE_<nome>} no Spring Security, então podem ser usados em
 * {@code @PreAuthorize("hasRole('REVIEWER')")}. São independentes (sem hierarquia).
 */
public enum Role {
    /** Cadastra agentes, escolhe o modelo de IA e envia os arquivos .md para revisão. */
    USER,
    /** Revisa os agentes e os arquivos .md. */
    REVIEWER,
    /** Gerencia os cadastros: disponibiliza o acesso de novas pessoas e encerra ou reativa os existentes. */
    ADMIN
}
