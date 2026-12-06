package com.felipejaber.argus.domain.review;

/** Decisão do revisor num ticket, na nomenclatura da governança. */
public enum TicketDecision {
    /** Favorável: o agente fica liberado para todos. O parecer é opcional. */
    APPROVED,
    /** Favorável com condicionantes: liberado, mas só pode ser usado nas condições descritas (obrigatórias). */
    APPROVED_WITH_CONDITIONS,
    /** Vetado: não é liberado. Motivos do NIST AI RMF e justificativa obrigatórios; pode permitir nova revisão. */
    VETOED;

    public boolean isFavorable() {
        return this != VETOED;
    }
}
