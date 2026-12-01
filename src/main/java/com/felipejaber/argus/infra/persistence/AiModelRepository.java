package com.felipejaber.argus.infra.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.felipejaber.argus.domain.aimodel.AiModel;

public interface AiModelRepository extends JpaRepository<AiModel, UUID> {

    @EntityGraph(attributePaths = "owner")
    Optional<AiModel> findWithOwnerById(UUID id);

    /** Revisor: todos os sites/modelos. */
    @EntityGraph(attributePaths = "owner")
    List<AiModel> findAllByOrderBySiteAscNameAsc();

    /** Usuário: as próprias propostas (qualquer status) e os modelos liberados. */
    @EntityGraph(attributePaths = "owner")
    @Query("""
            select m from AiModel m
            where m.owner.id = :userId or m.status = com.felipejaber.argus.domain.review.ReviewStatus.VALIDATED
            order by m.site, m.name
            """)
    List<AiModel> findVisibleTo(@Param("userId") UUID userId);

    boolean existsBySiteIgnoreCaseAndNameIgnoreCase(String site, String name);

    boolean existsBySiteIgnoreCaseAndNameIgnoreCaseAndIdNot(String site, String name, UUID id);
}
