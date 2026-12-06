package com.felipejaber.argus.domain.audit;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Registro da trilha de auditoria: quem fez o quê, sobre o quê e quando. Só é gravado, nunca alterado. Quem agiu e
 * o alvo ficam como texto (nome no momento do registro), sem chave estrangeira: o registro continua válido mesmo
 * que o cadastro seja excluído depois.
 */
@Getter
@Entity
@Table(name = "audit_events", indexes = @Index(name = "ix_audit_events_occurred_at", columnList = "occurred_at"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40, updatable = false)
    private AuditAction action;

    /** Nulo quando não há uma pessoa identificada (ex.: tentativa de login). */
    @Column(name = "actor_id", updatable = false)
    private UUID actorId;

    @Column(name = "actor_name", nullable = false, length = 120, updatable = false)
    private String actorName;

    /** Ex.: "Agente Suporte de TI", "Ticket #12", "Usuário marya@empresa.exemplo". */
    @Column(name = "target", length = 200, updatable = false)
    private String target;

    @Column(length = 500, updatable = false)
    private String details;

    @Column(name = "ip_address", length = 64, updatable = false)
    private String ipAddress;

    public AuditEvent(Instant occurredAt, AuditAction action, UUID actorId, String actorName, String target,
            String details, String ipAddress) {
        this.occurredAt = Objects.requireNonNull(occurredAt);
        this.action = Objects.requireNonNull(action);
        this.actorId = actorId;
        this.actorName = cut(Objects.requireNonNull(actorName), 120);
        this.target = cut(target, 200);
        this.details = cut(details, 500);
        this.ipAddress = cut(ipAddress, 64);
    }

    private static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
