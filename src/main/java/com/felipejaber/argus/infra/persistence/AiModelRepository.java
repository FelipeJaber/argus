package com.felipejaber.argus.infra.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.felipejaber.argus.domain.aimodel.AiModel;

public interface AiModelRepository extends JpaRepository<AiModel, UUID> {

    @EntityGraph(attributePaths = "registeredBy")
    List<AiModel> findAllByOrderBySiteAscNameAsc();

    boolean existsBySiteIgnoreCaseAndNameIgnoreCase(String site, String name);

    boolean existsByRegisteredById(UUID userId);
}
