package com.felipejaber.argus.infra.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.felipejaber.argus.domain.review.AssetType;
import com.felipejaber.argus.domain.review.ReviewTicket;

public interface ReviewTicketRepository extends JpaRepository<ReviewTicket, Long> {

    @EntityGraph(attributePaths = {"agent", "agent.model", "agent.owner", "model", "model.owner", "reviewer", "reasons"})
    Optional<ReviewTicket> findWithDetailsById(Long id);

    /** Tickets de um tipo de ativo, abertos (decision nula) ou respondidos; {@code ownerId} nulo = todos (revisor). */
    @EntityGraph(attributePaths = {"agent", "agent.model", "agent.owner", "model", "model.owner", "reviewer", "reasons"})
    @Query("""
            select t from ReviewTicket t
              left join t.agent a
              left join t.model m
            where t.type = :type
              and (:open = true and t.decision is null or :open = false and t.decision is not null)
              and (:ownerId is null or a.owner.id = :ownerId or m.owner.id = :ownerId)
            order by t.id desc
            """)
    List<ReviewTicket> search(@Param("type") AssetType type, @Param("open") boolean open,
            @Param("ownerId") UUID ownerId);

    /** Tickets dos agentes informados (mais recentes primeiro), para mostrar a última resposta de cada um. */
    @EntityGraph(attributePaths = {"reviewer", "reasons"})
    List<ReviewTicket> findByAgentIdInOrderByIdDesc(Collection<UUID> agentIds);

    /** Tickets dos sites/modelos informados (mais recentes primeiro), para mostrar a última resposta de cada um. */
    @EntityGraph(attributePaths = {"reviewer", "reasons"})
    List<ReviewTicket> findByModelIdInOrderByIdDesc(Collection<UUID> modelIds);

    void deleteByModelId(UUID modelId);
}
