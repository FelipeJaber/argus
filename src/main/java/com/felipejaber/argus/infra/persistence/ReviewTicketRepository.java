package com.felipejaber.argus.infra.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.felipejaber.argus.domain.review.ReviewTicket;

public interface ReviewTicketRepository extends JpaRepository<ReviewTicket, Long> {

    @EntityGraph(attributePaths = {"agent", "agent.model", "agent.owner", "reviewer", "reasons"})
    Optional<ReviewTicket> findWithDetailsById(Long id);

    /** Tickets abertos (decision nula) ou respondidos; {@code ownerId} nulo = todos (revisor). */
    @EntityGraph(attributePaths = {"agent", "agent.model", "agent.owner", "reviewer", "reasons"})
    @Query("""
            select t from ReviewTicket t
            where (:open = true and t.decision is null or :open = false and t.decision is not null)
              and (:ownerId is null or t.agent.owner.id = :ownerId)
            order by t.id desc
            """)
    List<ReviewTicket> search(@Param("open") boolean open, @Param("ownerId") UUID ownerId);

    /** Tickets dos agentes informados (mais recentes primeiro), para mostrar a última resposta de cada um. */
    @EntityGraph(attributePaths = {"reviewer", "reasons"})
    List<ReviewTicket> findByAgentIdInOrderByIdDesc(Collection<UUID> agentIds);

    /** Histórico de um agente: todas as solicitações e respostas, da primeira à última. */
    @EntityGraph(attributePaths = {"reviewer", "reasons"})
    List<ReviewTicket> findByAgentIdOrderByIdAsc(UUID agentId);

    /** Painel: tickets abertos no período, com o agente, quem pediu e quem respondeu. */
    @EntityGraph(attributePaths = {"agent", "agent.owner", "reviewer", "reasons"})
    List<ReviewTicket> findByOpenedAtGreaterThanEqualAndOpenedAtLessThan(Instant from, Instant to);

    @Query("select min(t.openedAt) from ReviewTicket t")
    Optional<Instant> findFirstOpenedAt();

    boolean existsByReviewerId(UUID reviewerId);
}
