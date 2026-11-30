package com.felipejaber.argus.infra.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.felipejaber.argus.domain.auth.AuthSession;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID> {

    @EntityGraph(attributePaths = "user")
    Optional<AuthSession> findWithUserById(UUID id);

    List<AuthSession> findByUserIdAndRevokedAtIsNull(UUID userId);
}
