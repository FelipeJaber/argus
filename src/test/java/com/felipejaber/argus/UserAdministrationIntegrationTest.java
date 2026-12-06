package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.auth.AuthSession;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;

/** Perfil administrador: disponibiliza, encerra e reativa cadastros, e fica fora da curadoria. */
public class UserAdministrationIntegrationTest extends IntegrationTestBase {

    private User admin;
    private String adminToken;

    @BeforeEach
    void setUp() throws Exception {
        admin = createUser("Ada", Role.ADMIN);
        adminToken = bearerFor(admin);
    }

    @Test
    void shouldLetOnlyAdminsManageUsers() throws Exception {
        String user = bearerFor(createUser("Juca", Role.USER));
        String reviewer = bearerFor(createUser("Karla", Role.REVIEWER));

        for (String token : List.of(user, reviewer)) {
            mvc.perform(get("/api/users/v1").header(HttpHeaders.AUTHORIZATION, token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            createAccount(token, "Nova", "nova@teste.local", "USER", "Senha1234").andExpect(status().isForbidden());
        }

        mvc.perform(get("/api/users/v1").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("Ada"))
                .andExpect(jsonPath("$[0].role").value("ADMIN"))
                .andExpect(jsonPath("$[1].role").value("USER"))
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    @Test
    void shouldKeepAdminOutOfCuration() throws Exception {
        for (String path : List.of("/api/agents/v1", "/api/models/v1", "/api/tickets/v1")) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, adminToken)).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        // Acompanha a governança pelo painel e pela trilha de auditoria, sem atuar na curadoria.
        for (String path : List.of("/api/dashboard/v1", "/api/audit/v1")) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, adminToken)).andExpect(status().isOk());
        }
    }

    @Test
    void shouldDeleteOnlyAccountsThatNeverLoggedIn() throws Exception {
        User never = createUser("Nunca", Role.USER);
        User used = createUser("Usou", Role.USER);
        login(used.getEmail(), PASSWORD).andExpect(status().isOk());

        mvc.perform(delete("/api/users/v1/{id}", used.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_HAS_HISTORY"));
        mvc.perform(delete("/api/users/v1/{id}", admin.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CANNOT_DELETE_SELF"));
        mvc.perform(delete("/api/users/v1/{id}", never.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerFor(createUser("Karla", Role.REVIEWER))))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/users/v1/{id}", never.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNoContent());
        assertFalse(users.existsById(never.getId()));
        mvc.perform(get("/api/users/v1").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(jsonPath("$[?(@.name == 'Nunca')]").isEmpty())
                .andExpect(jsonPath("$[?(@.name == 'Usou')].lastLoginAt").isNotEmpty());

        // A exclusão fica na trilha de auditoria, mesmo sem o cadastro existir mais.
        mvc.perform(get("/api/audit/v1?category=USERS").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(jsonPath("$.items[0].action").value("USER_DELETED"))
                .andExpect(jsonPath("$.items[0].target").value("Usuário Nunca (nunca@teste.local)"));
    }

    @Test
    void shouldCreateAccountThatCanLogIn() throws Exception {
        createAccount(adminToken, "  Nina Souza ", "Nina@Empresa.Exemplo", "REVIEWER", "Primeira1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Nina Souza"))
                .andExpect(jsonPath("$.email").value("nina@empresa.exemplo"))
                .andExpect(jsonPath("$.role").value("REVIEWER"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        login("nina@empresa.exemplo", "Primeira1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("REVIEWER"));

        createAccount(adminToken, "Outra Nina", "NINA@empresa.exemplo", "USER", "Segunda22")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
    }

    @Test
    void shouldValidateNewAccount() throws Exception {
        mvc.perform(post("/api/users/v1").header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"\", \"email\": \"x\", \"password\": \"curta\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.role").value("Escolha o perfil."))
                .andExpect(jsonPath("$.errors.password").exists());
        createAccount(adminToken, "Leo", "leo@teste.local", "USER", "somenteletras")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password").value("A senha precisa ter letras e números."));
        createAccount(adminToken, "Leo", "leo@teste.local", "CHEFE", "Senha1234").andExpect(status().isBadRequest());
    }

    @Test
    void shouldCloseAccountAndEndItsSessionsImmediately() throws Exception {
        User juca = createUser("Juca", Role.USER);
        MvcResult session = login(juca.getEmail(), PASSWORD).andExpect(status().isOk()).andReturn();
        String jucaToken = bearer(session);

        mvc.perform(post("/api/users/v1/{id}/deactivate", juca.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        // O access token, o refresh token e a senha param de valer na hora.
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, jucaToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/v1/refresh").cookie(refreshCookie(session)))
                .andExpect(status().isUnauthorized());
        login(juca.getEmail(), PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertEquals(0, sessions.findByUserIdAndRevokedAtIsNull(juca.getId()).size());
        assertEquals(List.of(RevocationReason.USER_DEACTIVATED), sessions.findAll().stream()
                .filter(s -> s.getRevokedAt() != null).map(AuthSession::getRevokedReason).toList());

        // Reativado, volta a entrar com a mesma senha.
        mvc.perform(post("/api/users/v1/{id}/activate", juca.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        login(juca.getEmail(), PASSWORD).andExpect(status().isOk());
    }

    @Test
    void shouldNotCloseOwnAccountNorReuseEmailOfClosedOne() throws Exception {
        mvc.perform(post("/api/users/v1/{id}/deactivate", admin.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CANNOT_DEACTIVATE_SELF"));
        mvc.perform(post("/api/users/v1/{id}/deactivate", UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isNotFound());

        User old = createUser("Antigo", Role.USER);
        mvc.perform(post("/api/users/v1/{id}/deactivate", old.getId()).header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk());
        createAccount(adminToken, "Antigo de novo", old.getEmail(), "USER", "Senha1234")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.detail").value("Este e-mail é de um cadastro encerrado. Reative-o na aba Encerrados."));
    }

    private ResultActions createAccount(String as, String name, String email, String role, String password)
            throws Exception {
        return mvc.perform(post("/api/users/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "%s", "email": "%s", "role": "%s", "password": "%s"}
                        """.formatted(name, email, role, password)));
    }
}
