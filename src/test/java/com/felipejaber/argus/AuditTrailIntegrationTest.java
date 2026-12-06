package com.felipejaber.argus;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.jayway.jsonpath.JsonPath;

/** Trilha de auditoria: cada ação relevante fica registrada com quem fez, sobre o quê e quando. */
public class AuditTrailIntegrationTest extends IntegrationTestBase {

    @Test
    void shouldRecordAccessRequestsOpinionsAndAccountChanges() throws Exception {
        User dona = createUser("Dona", Role.USER);
        String admin = bearerFor(createUser("Ada", Role.ADMIN));
        String reviewer = bearerFor(createUser("Revisora", Role.REVIEWER));
        login(dona.getEmail(), "senha-errada").andExpect(status().isUnauthorized());
        String user = bearerFor(dona);

        String model = registeredModel(reviewer, "OpenAI", "GPT-5");
        Integer ticket = JsonPath.read(body(sendAgent(user, "Assistente de RH", "HR", model).andReturn()),
                "$.lastTicket.id");
        answer(reviewer, ticket, "VETOED", "Expõe dados pessoais.", null, true).andExpect(status().isOk());
        mvc.perform(post("/api/users/v1").header(HttpHeaders.AUTHORIZATION, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Nova\", \"email\": \"nova@teste.local\", \"role\": \"USER\", \"password\": \"Senha1234\"}"))
                .andExpect(status().isCreated());

        // Mais recentes primeiro.
        audit(admin, "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(8))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.items[0].action").value("USER_CREATED"))
                .andExpect(jsonPath("$.items[0].actorName").value("Ada"))
                .andExpect(jsonPath("$.items[0].target").value("Usuário Nova (nova@teste.local)"))
                .andExpect(jsonPath("$.items[1].action").value("TICKET_VETOED"))
                .andExpect(jsonPath("$.items[1].category").value("AGENTS"))
                .andExpect(jsonPath("$.items[1].target").value("Ticket #%d · Agente Assistente de RH".formatted(ticket)))
                .andExpect(jsonPath("$.items[1].details").value("Motivos: [OTHER]. Parecer: Expõe dados pessoais."))
                .andExpect(jsonPath("$.items[2].action").value("AGENT_SUBMITTED"))
                .andExpect(jsonPath("$.items[2].actorName").value("Dona"))
                .andExpect(jsonPath("$.items[3].action").value("MODEL_REGISTERED"));

        // Por categoria e por texto.
        audit(admin, "category=ACCESS")
                .andExpect(jsonPath("$.totalItems").value(4))
                .andExpect(jsonPath("$.items[?(@.action == 'LOGIN_FAILED')].target").value("Conta dona@teste.local"))
                .andExpect(jsonPath("$.items[?(@.action == 'LOGIN_FAILED')].actorName").value("Não identificado"))
                .andExpect(jsonPath("$.items[?(@.action == 'LOGIN_FAILED')].ipAddress").value("127.0.0.1"));
        audit(admin, "category=AGENTS").andExpect(jsonPath("$.totalItems").value(2));
        audit(admin, "q=assistente de rh").andExpect(jsonPath("$.totalItems").value(2));
        audit(admin, "q=ninguém").andExpect(jsonPath("$.totalItems").value(0));
        audit(admin, "category=OUTRA").andExpect(status().isBadRequest());
    }

    /** A trilha tem os logins, os IPs e os dados das contas: só o administrador consulta. */
    @Test
    void shouldBeAvailableToAdminsOnly() throws Exception {
        audit(bearerFor(createUser("Revisora", Role.REVIEWER)), "").andExpect(status().isForbidden());
        audit(bearerFor(createUser("Revisor", Role.REVIEWER)), "category=ACCESS").andExpect(status().isForbidden());
        audit(bearerFor(createUser("Dona", Role.USER)), "").andExpect(status().isForbidden());
        mvc.perform(get("/api/audit/v1")).andExpect(status().isUnauthorized());
    }

    private ResultActions audit(String as, String query) throws Exception {
        return mvc.perform(get("/api/audit/v1?" + query).header(HttpHeaders.AUTHORIZATION, as));
    }
}
