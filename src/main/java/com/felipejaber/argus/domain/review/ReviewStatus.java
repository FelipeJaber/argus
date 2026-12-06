package com.felipejaber.argus.domain.review;

/**
 * Situação de um agente na curadoria. IN_REVIEW: há um ticket aberto · APPROVED: parecer favorável (com ou sem
 * condicionantes), liberado para todos · VETOED: vetado (o revisor decide se o dono pode editar e reenviar).
 */
public enum ReviewStatus {
    IN_REVIEW,
    APPROVED,
    VETOED
}
