package com.felipejaber.argus.application.audit;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditAction.Category;
import com.felipejaber.argus.domain.audit.AuditEvent;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AuditEventRepository;
import com.felipejaber.argus.presentation.dtos.AuditEventResponse;
import com.felipejaber.argus.presentation.dtos.PageResponse;

import lombok.RequiredArgsConstructor;

/**
 * Trilha de auditoria. Os registros entram na mesma transação da ação: se a ação é desfeita, o registro também.
 * Nos logins recusados a transação é mantida (noRollbackFor), então a tentativa fica registrada.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    public static final int PAGE_SIZE = 50;

    private final AuditEventRepository events;
    private final Clock clock;

    public void record(AuditAction action, CurrentUser actor, String target, String details) {
        events.save(new AuditEvent(clock.instant(), action, actor.id(), actor.name(), target, details, null));
    }

    public void record(AuditAction action, User actor, String target, String details, String ipAddress) {
        record(action, actor.getId(), actor.getName(), target, details, ipAddress);
    }

    /** Sem uma pessoa identificada (ex.: senha errada numa conta): {@code actorId} nulo. */
    public void record(AuditAction action, UUID actorId, String actorName, String target, String details,
            String ipAddress) {
        events.save(new AuditEvent(clock.instant(), action, actorId, actorName, target, details, ipAddress));
    }

    /** Mais recentes primeiro, 50 por página. {@code category} nula = todas; {@code text} busca em quem, alvo e detalhes. */
    @Transactional(readOnly = true)
    public PageResponse<AuditEventResponse> search(Category category, String text, int page) {
        Set<AuditAction> actions = EnumSet.noneOf(AuditAction.class);
        for (AuditAction action : AuditAction.values()) {
            if (category == null || action.category() == category) {
                actions.add(action);
            }
        }
        String like = text == null || text.isBlank() ? "%" : "%" + text.trim().toLowerCase(Locale.ROOT) + "%";
        return PageResponse.from(events.search(actions, like, PageRequest.of(Math.max(page, 0), PAGE_SIZE))
                .map(AuditEventResponse::from));
    }
}
