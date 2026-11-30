package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.infra.config.security.InvalidTokenException;
import com.felipejaber.argus.infra.config.security.JwtService;

public class JwtServiceTest {

    private static final String SECRET = "a-very-long-test-secret-value-1234567890";

    private JwtService jwtService;
    private CurrentUser user;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(SECRET, 60000, 600000);
        user = new CurrentUser(UUID.randomUUID(), "ana@teste.local", "Ana", Role.REVIEWER, UUID.randomUUID());
    }

    @Test
    void shouldGenerateValidTokenWithUserSessionAndRole() {
        String token = jwtService.generateToken(user);

        assertNotNull(token);
        assertEquals(user, jwtService.verify(token));
    }

    @Test
    void shouldRejectWeakSecret() {
        // The secret length must be at least 32 characters
        assertThrows(IllegalStateException.class, () -> new JwtService("weak-secret", 60000, 600000));
    }

    @Test
    void shouldRejectInvalidToken() {
        assertThrows(InvalidTokenException.class, () -> jwtService.verify("not-a-jwt"));
    }

    @Test
    void shouldRejectTokenSignedWithAnotherSecret() {
        String token = new JwtService("another-very-long-test-secret-value-0987654321", 60000, 600000)
                .generateToken(user);

        assertThrows(InvalidTokenException.class, () -> jwtService.verify(token));
    }

    @Test
    void shouldRejectExpiredToken() throws InterruptedException {
        JwtService shortLived = new JwtService(SECRET, 1, 600000); // 1 ms
        String token = shortLived.generateToken(user);

        Thread.sleep(1100); // o JWT guarda a expiração em segundos

        assertThrows(InvalidTokenException.class, () -> shortLived.verify(token));
    }
}
