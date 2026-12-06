package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;

import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditAction.Category;
import com.felipejaber.argus.domain.audit.AuditEvent;

public record AuditEventResponse(Long id, Instant occurredAt, AuditAction action, Category category, String actorName,
        String target, String details, String ipAddress) {

    public static AuditEventResponse from(AuditEvent e) {
        return new AuditEventResponse(e.getId(), e.getOccurredAt(), e.getAction(), e.getAction().category(),
                e.getActorName(), e.getTarget(), e.getDetails(), e.getIpAddress());
    }
}
