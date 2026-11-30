package com.felipejaber.argus.domain.agent;

/**
 * IN_REVIEW: há um ticket aberto · VALIDATED: liberado para todos · VETOED: vetado (o revisor decide se o dono
 * pode editar e reenviar).
 */
public enum AgentStatus {
    IN_REVIEW,
    VALIDATED,
    VETOED
}
