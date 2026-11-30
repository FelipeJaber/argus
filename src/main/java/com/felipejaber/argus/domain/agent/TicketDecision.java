package com.felipejaber.argus.domain.agent;

/** Resposta do revisor a um ticket. */
public enum TicketDecision {
    /** Validado: o agente fica liberado para todos os usuários. */
    VALIDATED,
    /** Vetado: com explicação obrigatória; pode ou não permitir edição e nova revisão. */
    VETOED
}
