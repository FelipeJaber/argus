package com.felipejaber.argus.domain.review;

/** Resposta do revisor a um ticket. */
public enum TicketDecision {
    /** Validado: o agente ou modelo fica liberado para todos os usuários. */
    VALIDATED,
    /** Vetado: com explicação obrigatória; pode ou não permitir edição e nova revisão. */
    VETOED
}
