package com.felipejaber.argus.domain.review;

/**
 * Motivos de veto, alinhados às características de IA confiável do NIST AI RMF 1.0 (NIST AI 100-1, seção 3).
 * Ao vetar, o revisor marca pelo menos um; "Outro" fica para o que não se encaixa e é descrito na explicação.
 */
public enum ReviewReason {
    /** NIST: Valid and Reliable. Resultados sem validação ou pouco confiáveis. */
    RELIABILITY,
    /** NIST: Safe. Pode causar dano ou decidir algo crítico sem supervisão humana. */
    SAFETY,
    /** NIST: Secure and Resilient. Risco de vazamento, invasão ou uso indevido de credenciais. */
    SECURITY,
    /** NIST: Accountable and Transparent. Autoria, finalidade ou responsável pouco claros. */
    TRANSPARENCY,
    /** NIST: Explainable and Interpretable. Não dá para entender ou justificar as respostas. */
    EXPLAINABILITY,
    /** NIST: Privacy-Enhanced. Expõe ou usa dados pessoais sem necessidade (LGPD). */
    PRIVACY,
    /** NIST: Fair, with Harmful Bias Managed. Pode tratar pessoas ou grupos de forma injusta. */
    FAIRNESS,
    /** Fora das características do NIST: descrito na explicação. */
    OTHER
}
