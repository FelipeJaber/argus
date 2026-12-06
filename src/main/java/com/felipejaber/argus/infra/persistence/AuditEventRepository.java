package com.felipejaber.argus.infra.persistence;

import java.util.Collection;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditEvent;

public interface AuditEventRepository extends JpaRepository<AuditEvent, Long> {

    /** {@code text} já vem em minúsculas e entre %…% (ou só "%" para não filtrar). */
    @Query("""
            select e from AuditEvent e
            where e.action in :actions
              and (lower(e.actorName) like :text or lower(coalesce(e.target, '')) like :text
                   or lower(coalesce(e.details, '')) like :text)
            order by e.occurredAt desc, e.id desc
            """)
    Page<AuditEvent> search(@Param("actions") Collection<AuditAction> actions, @Param("text") String text,
            Pageable pageable);
}
