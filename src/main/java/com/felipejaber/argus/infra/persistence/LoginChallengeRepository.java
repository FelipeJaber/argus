package com.felipejaber.argus.infra.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.felipejaber.argus.domain.auth.LoginChallenge;

public interface LoginChallengeRepository extends JpaRepository<LoginChallenge, UUID> {

    @EntityGraph(attributePaths = "user")
    Optional<LoginChallenge> findWithUserById(UUID id);

    void deleteByUserId(UUID userId);
}
