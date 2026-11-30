package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;

/** Fluxo completo de autenticação com a cadeia de segurança real. */
public class AuthenticationIntegrationTest extends IntegrationTestBase {

    @Test
    void shouldLoginAndAccessProtectedEndpoint() throws Exception {
        createUser("Ana", Role.USER);

        MvcResult login = login("ana@teste.local", PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andReturn();

        String setCookie = login.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("SameSite=Strict"));
        assertTrue(setCookie.contains("Path=/api/auth/v1"));

        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ana@teste.local"));
        mvc.perform(get("/api/auth/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer token-falso"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectWrongPasswordAndUnknownEmailWithTheSameError() throws Exception {
        createUser("Bia", Role.USER);

        login("bia@teste.local", "senha-errada")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login("ninguem@teste.local", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void shouldLockAccountAfterTooManyFailedLogins() throws Exception {
        createUser("Caio", Role.USER);

        for (int i = 0; i < 3; i++) { // argus.security.max-failed-logins=3 no perfil de teste
            login("caio@teste.local", "senha-errada").andExpect(status().isUnauthorized());
        }
        login("caio@teste.local", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        clock.advance(Duration.ofMinutes(16));
        login("caio@teste.local", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void shouldNotLoginInactiveUser() throws Exception {
        User user = createUser("Davi", Role.USER);
        user.deactivate();
        users.save(user);

        login("davi@teste.local", PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRotateRefreshTokenOnEveryUse() throws Exception {
        createUser("Eva", Role.USER);
        Cookie first = refreshCookie(login("eva@teste.local", PASSWORD).andReturn());

        MvcResult refreshed = mvc.perform(post("/api/auth/v1/refresh").cookie(first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        Cookie second = refreshCookie(refreshed);

        assertNotEquals(first.getValue(), second.getValue());
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(refreshed)))
                .andExpect(status().isOk());
    }

    @Test
    void shouldAcceptPreviousRefreshTokenOnlyWithinGraceWindow() throws Exception {
        createUser("Fabi", Role.USER);
        Cookie first = refreshCookie(login("fabi@teste.local", PASSWORD).andReturn());
        mvc.perform(post("/api/auth/v1/refresh").cookie(first)).andExpect(status().isOk());

        // Duas abas renovando ao mesmo tempo: o token anterior ainda vale por alguns segundos, sem nova rotação.
        MvcResult race = mvc.perform(post("/api/auth/v1/refresh").cookie(first))
                .andExpect(status().isOk())
                .andReturn();
        assertNull(race.getResponse().getHeader(HttpHeaders.SET_COOKIE));
    }

    @Test
    void shouldRevokeWholeSessionWhenOldRefreshTokenIsReused() throws Exception {
        createUser("Gabi", Role.USER);
        MvcResult login = login("gabi@teste.local", PASSWORD).andReturn();
        Cookie first = refreshCookie(login);
        Cookie second = refreshCookie(mvc.perform(post("/api/auth/v1/refresh").cookie(first)).andReturn());

        clock.advance(Duration.ofSeconds(11)); // fora da janela de tolerância: possível roubo
        mvc.perform(post("/api/auth/v1/refresh").cookie(first))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        // A sessão inteira caiu: nem o token mais novo nem o access token valem mais.
        mvc.perform(post("/api/auth/v1/refresh").cookie(second)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldInvalidateAccessTokenImmediatelyOnLogout() throws Exception {
        createUser("Hugo", Role.USER);
        MvcResult login = login("hugo@teste.local", PASSWORD).andReturn();

        MvcResult logout = mvc.perform(post("/api/auth/v1/logout").cookie(refreshCookie(login)))
                .andExpect(status().isNoContent())
                .andReturn();

        assertTrue(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(login)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/v1/refresh").cookie(refreshCookie(login)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldEndEverySessionOnLogoutAll() throws Exception {
        User iris = createUser("Iris", Role.USER);
        MvcResult notebook = login("iris@teste.local", PASSWORD).andReturn();
        MvcResult phone = login("iris@teste.local", PASSWORD).andReturn();

        mvc.perform(post("/api/auth/v1/logout-all").header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(phone)))
                .andExpect(status().isUnauthorized());
        assertEquals(0, sessions.findByUserIdAndRevokedAtIsNull(iris.getId()).size());
    }

    @Test
    void shouldEnforceRolesWithPreAuthorize() throws Exception {
        User juca = createUser("Juca", Role.USER);
        User karla = createUser("Karla", Role.REVIEWER);

        mvc.perform(get("/api/test/reviewer-only").header(HttpHeaders.AUTHORIZATION, bearerFor(juca)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/test/reviewer-only").header(HttpHeaders.AUTHORIZATION, bearerFor(karla)))
                .andExpect(status().isOk());
    }

    @Test
    void shouldReturnFieldErrorsForInvalidLoginPayload() throws Exception {
        mvc.perform(post("/api/auth/v1/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\": \"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists());
    }
}
