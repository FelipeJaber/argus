package com.felipejaber.argus.domain.review;

/**
 * Situação de um ativo (agente ou site/modelo) na curadoria. IN_REVIEW: há um ticket aberto · VALIDATED: liberado
 * para todos · VETOED: vetado (o revisor decide se o dono pode editar e reenviar).
 */
public enum ReviewStatus {
    IN_REVIEW,
    VALIDATED,
    VETOED
}
