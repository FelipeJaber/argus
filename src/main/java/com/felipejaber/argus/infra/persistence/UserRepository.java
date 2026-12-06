package com.felipejaber.argus.infra.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    List<User> findAllByOrderByNameAsc();

    List<User> findByRoleOrderByNameAsc(Role role);
}
