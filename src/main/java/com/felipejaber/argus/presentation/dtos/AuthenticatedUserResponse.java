package com.felipejaber.argus.presentation.dtos;

/** Access token no corpo (o frontend guarda só em memória); o refresh token vai em cookie HttpOnly. */
public record AuthenticatedUserResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserResponse user
) {
}
