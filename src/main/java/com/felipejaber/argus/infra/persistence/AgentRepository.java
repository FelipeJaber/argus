package com.felipejaber.argus.infra.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.felipejaber.argus.domain.agent.Agent;

public interface AgentRepository extends JpaRepository<Agent, UUID> {

    @EntityGraph(attributePaths = {"model", "owner"})
    Optional<Agent> findWithDetailsById(UUID id);

    /** Revisor: todos os agentes. */
    @EntityGraph(attributePaths = {"model", "owner"})
    @Query("select a from Agent a")
    List<Agent> findAllWithDetails();

    /** Usuário: os próprios (qualquer status) e os liberados de todo mundo. */
    @EntityGraph(attributePaths = {"model", "owner"})
    @Query("""
            select a from Agent a
            where a.owner.id = :userId or a.status = com.felipejaber.argus.domain.review.ReviewStatus.APPROVED
            """)
    List<Agent> findVisibleTo(@Param("userId") UUID userId);

    boolean existsByModelId(UUID modelId);

    boolean existsByOwnerId(UUID ownerId);

    /** Quantos agentes usam cada modelo: [id do modelo, quantidade]. */
    @Query("select a.model.id, count(a) from Agent a group by a.model.id")
    List<Object[]> countByModel();
}
