package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.jayway.jsonpath.JsonPath;

/** Sessões abertas nas configurações: cada pessoa vê só as próprias e pode encerrar qualquer uma delas. */
public class ActiveSessionsIntegrationTest extends IntegrationTestBase {

    private static final String PHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_6 like Mac OS X) AppleWebKit/605.1.15 "
            + "(KHTML, like Gecko) Version/18.6 Mobile/15E148 Safari/604.1";
    private static final String NOTEBOOK = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/142.0.0.0 Safari/537.36";

    @Test
    void shouldListOnlyOwnOpenSessionsWithTheCurrentOneFirst() throws Exception {
        User iris = createUser("Iris", Role.USER);
        MvcResult phone = loginFrom(iris, PHONE);
        clock.advance(Duration.ofMinutes(5));
        loginFrom(iris, NOTEBOOK);
        MvcResult ended = loginFrom(iris, "Navegador encerrado");
        mvc.perform(post("/api/auth/v1/logout").cookie(refreshCookie(ended))).andExpect(status().isNoContent());
        bearerFor(createUser("Outra", Role.USER));

        mvc.perform(get("/api/auth/v1/sessions").header(HttpHeaders.AUTHORIZATION, bearer(phone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[0].userAgent").value(PHONE))
                .andExpect(jsonPath("$[0].ipAddress").value("127.0.0.1"))
                .andExpect(jsonPath("$[0].startedAt").isNotEmpty())
                .andExpect(jsonPath("$[0].lastActiveAt").isNotEmpty())
                .andExpect(jsonPath("$[1].current").value(false))
                .andExpect(jsonPath("$[1].userAgent").value(NOTEBOOK));
        mvc.perform(get("/api/auth/v1/sessions")).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldEndAnotherSessionRightAway() throws Exception {
        User iris = createUser("Iris", Role.USER);
        MvcResult notebook = loginFrom(iris, NOTEBOOK);
        MvcResult phone = loginFrom(iris, PHONE);
        UUID phoneSession = otherSession(notebook);

        MvcResult end = mvc.perform(delete("/api/auth/v1/sessions/{id}", phoneSession)
                        .header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isNoContent())
                .andReturn();

        // Só a outra sessão caiu: o cookie desta continua, e o celular perde o acesso na hora.
        assertNull(end.getResponse().getHeader(HttpHeaders.SET_COOKIE));
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(phone)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/v1/refresh").cookie(refreshCookie(phone))).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/v1/sessions").header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(jsonPath("$.length()").value(1));
        assertEquals(RevocationReason.ENDED_BY_USER, sessions.findById(phoneSession).orElseThrow().getRevokedReason());

        // Já encerrada: não há mais o que encerrar.
        mvc.perform(delete("/api/auth/v1/sessions/{id}", phoneSession).header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isNotFound());

        // Fica na trilha de auditoria, que só o administrador consulta.
        mvc.perform(get("/api/audit/v1?category=ACCESS")
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(createUser("Ada", Role.ADMIN))))
                .andExpect(jsonPath("$.items[?(@.action == 'SESSION_ENDED')].actorName").value("Iris"))
                .andExpect(jsonPath("$.items[?(@.action == 'SESSION_ENDED')].target").value("Conta iris@teste.local"))
                .andExpect(jsonPath("$.items[?(@.action == 'SESSION_ENDED')].ipAddress").value("127.0.0.1"));
    }

    @Test
    void shouldNotEndSomeoneElsesSession() throws Exception {
        MvcResult iris = loginFrom(createUser("Iris", Role.USER), NOTEBOOK);
        MvcResult other = loginFrom(createUser("Outra", Role.REVIEWER), PHONE);
        UUID otherSession = currentSession(other);

        mvc.perform(delete("/api/auth/v1/sessions/{id}", otherSession).header(HttpHeaders.AUTHORIZATION, bearer(iris)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isOk());
    }

    @Test
    void shouldLogOutWhenEndingTheCurrentSession() throws Exception {
        MvcResult notebook = loginFrom(createUser("Iris", Role.USER), NOTEBOOK);

        MvcResult end = mvc.perform(delete("/api/auth/v1/sessions/{id}", currentSession(notebook))
                        .header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isNoContent())
                .andReturn();

        assertTrue(end.getResponse().getHeader(HttpHeaders.SET_COOKIE).contains("Max-Age=0"));
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(notebook)))
                .andExpect(status().isUnauthorized());
    }

    private MvcResult loginFrom(User user, String userAgent) throws Exception {
        return mvc.perform(post("/api/auth/v1/login")
                        .header(HttpHeaders.USER_AGENT, userAgent)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(user.getEmail(), PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
    }

    private UUID currentSession(MvcResult login) throws Exception {
        return session(login, 0);
    }

    /** A atual vem primeiro; com duas sessões abertas, a outra é a segunda. */
    private UUID otherSession(MvcResult login) throws Exception {
        return session(login, 1);
    }

    private UUID session(MvcResult login, int index) throws Exception {
        MvcResult list = mvc.perform(get("/api/auth/v1/sessions").header(HttpHeaders.AUTHORIZATION, bearer(login)))
                .andExpect(status().isOk())
                .andReturn();
        return UUID.fromString(JsonPath.read(body(list), "$[%d].id".formatted(index)));
    }
}
