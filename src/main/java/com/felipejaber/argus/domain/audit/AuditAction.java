package com.felipejaber.argus.domain.audit;

/** O que aconteceu, agrupado por categoria (os filtros da tela de auditoria). */
public enum AuditAction {
    LOGIN_SUCCEEDED(Category.ACCESS),
    LOGIN_FAILED(Category.ACCESS),
    MFA_FAILED(Category.ACCESS),
    ACCOUNT_LOCKED(Category.ACCESS),
    PASSWORD_CHANGED(Category.ACCESS),
    SESSION_ENDED(Category.ACCESS),

    USER_CREATED(Category.USERS),
    USER_DEACTIVATED(Category.USERS),
    USER_ACTIVATED(Category.USERS),
    USER_DELETED(Category.USERS),

    AGENT_SUBMITTED(Category.AGENTS),
    AGENT_RESUBMITTED(Category.AGENTS),
    TICKET_APPROVED(Category.AGENTS),
    TICKET_APPROVED_WITH_CONDITIONS(Category.AGENTS),
    TICKET_VETOED(Category.AGENTS),

    MODEL_REGISTERED(Category.MODELS),
    MODEL_REMOVED(Category.MODELS);

    public enum Category { ACCESS, USERS, AGENTS, MODELS }

    private final Category category;

    AuditAction(Category category) {
        this.category = category;
    }

    public Category category() {
        return category;
    }
}
