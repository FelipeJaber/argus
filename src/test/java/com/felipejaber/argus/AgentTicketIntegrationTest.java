package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.user.Role;
import com.jayway.jsonpath.JsonPath;

/** Sites/modelos e o fluxo de tickets: o usuário envia o agente e o revisor valida ou veta. */
public class AgentTicketIntegrationTest extends IntegrationTestBase {

    private String owner;
    private String otherUser;
    private String reviewer;

    @BeforeEach
    void setUp() throws Exception {
        owner = bearerFor(createUser("Dona", Role.USER));
        otherUser = bearerFor(createUser("Outra", Role.USER));
        reviewer = bearerFor(createUser("Revisora", Role.REVIEWER));
    }

    // --- sites e modelos ---

    @Test
    void shouldLetOnlyReviewersManageModels() throws Exception {
        createModel(owner, "OpenAI", "GPT-5").andExpect(status().isForbidden());
        createModel(reviewer, "OpenAI", "GPT-5")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.site").value("OpenAI"));
        createModel(reviewer, "openai", "gpt-5")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_ALREADY_EXISTS"));

        mvc.perform(get("/api/models/v1").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void shouldNotRemoveModelInUse() throws Exception {
        String modelId = id(createModel(reviewer, "Anthropic", "Claude Sonnet 5.5"));
        String unused = id(createModel(reviewer, "Google", "Gemini 2.5 Pro"));
        sendAgent(owner, modelId);

        mvc.perform(delete("/api/models/v1/{id}", modelId).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_IN_USE"));
        mvc.perform(delete("/api/models/v1/{id}", unused).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isNoContent());
    }

    // --- tickets ---

    @Test
    void shouldReleaseAgentToEveryoneOnlyAfterValidation() throws Exception {
        String modelId = id(createModel(reviewer, "Anthropic", "Claude Sonnet 5.5"));

        // 1) Usuária envia: o agente fica em revisão e abre um ticket.
        MvcResult sent = sendAgent(owner, modelId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.lastTicket.id").isNumber())
                .andExpect(jsonPath("$.lastTicket.decision").doesNotExist())
                .andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer ticketId = JsonPath.read(body(sent), "$.lastTicket.id");

        // 2) Outro usuário ainda não vê o agente; o revisor vê o ticket aberto.
        mvc.perform(get("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/tickets/v1?status=open").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].agent.instructions").value("# Prompt\nResponda sobre RH."));

        // 3) Só o revisor responde; validado com ressalvas, o agente é liberado.
        answer(owner, ticketId, "VALIDATED", null, null, false).andExpect(status().isForbidden());
        answer(reviewer, ticketId, "VALIDATED", "Instruções claras.", "Não usar com dados de clientes.", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("VALIDATED"))
                .andExpect(jsonPath("$.agent.status").value("VALIDATED"));
        answer(reviewer, ticketId, "VETOED", "Mudei de ideia", null, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TICKET_ALREADY_ANSWERED"));

        // 4) Agora todos veem o agente, com as ressalvas.
        mvc.perform(get("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lastTicket.reservations").value("Não usar com dados de clientes."));
        mvc.perform(get("/api/tickets/v1?status=answered").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void shouldAllowEditAndNewReviewOnlyWhenReviewerPermits() throws Exception {
        String modelId = id(createModel(reviewer, "OpenAI", "GPT-5"));
        MvcResult sent = sendAgent(owner, modelId).andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer firstTicket = JsonPath.read(body(sent), "$.lastTicket.id");

        // Vetar exige explicação.
        answer(reviewer, firstTicket, "VETOED", " ", null, true)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXPLANATION_REQUIRED"));
        answer(reviewer, firstTicket, "VETOED", "Remova o telefone pessoal.", "Use o canal oficial.", true)
                .andExpect(jsonPath("$.agent.status").value("VETOED"));

        // Nova revisão permitida: a dona edita e um novo ticket é aberto.
        MvcResult resent = editAgent(owner, agentId, modelId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andReturn();
        Integer secondTicket = JsonPath.read(body(resent), "$.lastTicket.id");
        assertNotEquals(firstTicket, secondTicket);

        // Vetado de novo, agora sem nova revisão: edição bloqueada.
        answer(reviewer, secondTicket, "VETOED", "Finalidade não permitida.", null, false)
                .andExpect(jsonPath("$.allowResubmission").value(false));
        editAgent(owner, agentId, modelId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AGENT_NOT_EDITABLE"));
        editAgent(otherUser, agentId, modelId).andExpect(status().isNotFound());
    }

    @Test
    void shouldLetOnlyUsersSendAgentsAndValidateFields() throws Exception {
        String modelId = id(createModel(reviewer, "OpenAI", "GPT-5"));
        sendAgent(reviewer, modelId).andExpect(status().isForbidden());

        mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.modelId").exists());
    }

    // --- apoio ---

    private ResultActions createModel(String as, String site, String name) throws Exception {
        return mvc.perform(post("/api/models/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"site\": \"%s\", \"name\": \"%s\", \"url\": \"https://exemplo.com\"}".formatted(site, name)));
    }

    private ResultActions sendAgent(String as, String modelId) throws Exception {
        return mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(agentJson("Assistente de RH", modelId)));
    }

    private ResultActions editAgent(String as, String agentId, String modelId) throws Exception {
        return mvc.perform(put("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(agentJson("Assistente de RH v2", modelId)));
    }

    private ResultActions answer(String as, Integer ticketId, String decision, String explanation, String reservations,
            boolean allowResubmission) throws Exception {
        return mvc.perform(post("/api/tickets/v1/{id}/answer", ticketId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"decision": "%s", "explanation": %s, "reservations": %s, "allowResubmission": %s}
                        """.formatted(decision, quote(explanation), quote(reservations), allowResubmission)));
    }

    private static String agentJson(String name, String modelId) {
        return """
                {"name": "%s", "description": "Tira dúvidas de RH.",
                 "instructions": "# Prompt\\nResponda sobre RH.", "modelId": "%s"}
                """.formatted(name, modelId);
    }

    private static String quote(String text) {
        return text == null ? "null" : "\"" + text + "\"";
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(body(result.andReturn()), "$.id");
    }
}
