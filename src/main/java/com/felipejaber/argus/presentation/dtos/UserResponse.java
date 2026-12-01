package com.felipejaber.argus.presentation.dtos;

import java.time.Instant;
import java.util.UUID;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;

public record UserResponse(
        UUID id,
        String name,
        String email,
        Role role,
        boolean active,
        Instant lastLoginAt,
        Instant createdAt
) {
    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getRole(), user.isActive(),
                user.getLastLoginAt(), user.getCreatedAt());
    }
}
