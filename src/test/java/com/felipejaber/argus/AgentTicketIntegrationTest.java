package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.user.Role;
import com.jayway.jsonpath.JsonPath;

/** Fluxo de tickets dos agentes: o usuário envia o agente e o revisor valida ou veta. */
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

    @Test
    void shouldReleaseAgentToEveryoneOnlyAfterValidation() throws Exception {
        String modelId = approvedModel(owner, reviewer, "Anthropic", "Claude Sonnet 5.5");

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
        mvc.perform(get("/api/tickets/v1?status=open&type=agent").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("AGENT"))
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

        // 4) Agora todos veem o agente, com as ressalvas. O histórico de agentes não mistura os tickets de modelo.
        mvc.perform(get("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lastTicket.reservations").value("Não usar com dados de clientes."));
        mvc.perform(get("/api/tickets/v1?status=answered").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("AGENT"));
    }

    @Test
    void shouldAllowEditAndNewReviewOnlyWhenReviewerPermits() throws Exception {
        String modelId = approvedModel(owner, reviewer, "OpenAI", "GPT-5");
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
    void shouldRequireNistReasonsToVeto() throws Exception {
        String modelId = approvedModel(owner, reviewer, "OpenAI", "GPT-5");
        Integer toValidate = JsonPath.read(body(sendAgent(owner, modelId).andReturn()), "$.lastTicket.id");
        MvcResult sent = sendAgent(owner, modelId).andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer toVeto = JsonPath.read(body(sent), "$.lastTicket.id");

        // Ao validar, motivos não se aplicam e são descartados.
        answer(reviewer, toValidate, "VALIDATED", List.of("PRIVACY"), null, null, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons.length()").value(0));

        // Vetar sem motivo ou com motivo fora da lista é recusado.
        answer(reviewer, toVeto, "VETOED", List.of(), "Dados de candidatos.", null, false)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        answer(reviewer, toVeto, "VETOED", List.of("QUALQUER"), "Dados de candidatos.", null, false)
                .andExpect(status().isBadRequest());

        // Com motivos: ficam no ticket, na ordem do NIST AI RMF, e a dona vê no agente.
        answer(reviewer, toVeto, "VETOED", List.of("FAIRNESS", "PRIVACY"), "Dados de candidatos.", null, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons[0]").value("PRIVACY"))
                .andExpect(jsonPath("$.reasons[1]").value("FAIRNESS"));
        mvc.perform(get("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.lastTicket.reasons.length()").value(2))
                .andExpect(jsonPath("$.lastTicket.reasons[0]").value("PRIVACY"));
        mvc.perform(get("/api/tickets/v1?status=answered").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$[0].reasons[1]").value("FAIRNESS"));
    }

    @Test
    void shouldLetOnlyUsersSendAgentsAndValidateFields() throws Exception {
        String modelId = approvedModel(owner, reviewer, "OpenAI", "GPT-5");
        sendAgent(reviewer, modelId).andExpect(status().isForbidden());

        mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.modelId").exists());
    }

    // --- apoio ---

    private ResultActions sendAgent(String as, String modelId) throws Exception {
        return mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(agentJson("Assistente de RH", modelId)));
    }

    private ResultActions editAgent(String as, String agentId, String modelId) throws Exception {
        return mvc.perform(put("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(agentJson("Assistente de RH v2", modelId)));
    }

    private static String agentJson(String name, String modelId) {
        return """
                {"name": "%s", "description": "Tira dúvidas de RH.",
                 "instructions": "# Prompt\\nResponda sobre RH.", "modelId": "%s"}
                """.formatted(name, modelId);
    }
}
