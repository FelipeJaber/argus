package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.jayway.jsonpath.JsonPath;

/**
 * Fluxo de curadoria dos agentes: o usuário solicita a liberação com o arquivo .md e um modelo homologado, e o
 * revisor dá o parecer (favorável, favorável com condicionantes ou vetado), dentro ou fora do SLA.
 */
public class AgentTicketIntegrationTest extends IntegrationTestBase {

    private String owner;
    private String otherUser;
    private String reviewer;
    private User reviewerUser;
    private String modelId;

    @BeforeEach
    void setUp() throws Exception {
        owner = bearerFor(createUser("Dona", Role.USER));
        otherUser = bearerFor(createUser("Outra", Role.USER));
        reviewerUser = createUser("Revisora", Role.REVIEWER);
        reviewer = bearerFor(reviewerUser);
        modelId = registeredModel(reviewer, "Anthropic", "Claude Sonnet 5.5");
    }

    @Test
    void shouldReleaseAgentToEveryoneOnlyAfterFavorableOpinion() throws Exception {
        // 1) Usuária solicita: o agente fica em revisão e abre um ticket com prazo de 5 dias (SLA).
        MvcResult sent = sendAgent(owner, "Assistente de RH", "HR", modelId)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.department").value("HR"))
                .andExpect(jsonPath("$.instructionsFileName").value("assistente-rh.md"))
                .andExpect(jsonPath("$.lastTicket.id").isNumber())
                .andExpect(jsonPath("$.lastTicket.decision").doesNotExist())
                .andExpect(jsonPath("$.lastTicket.slaBreached").value(false))
                .andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer ticketId = JsonPath.read(body(sent), "$.lastTicket.id");
        Instant openedAt = Instant.parse(JsonPath.read(body(sent), "$.lastTicket.openedAt"));
        Instant dueAt = Instant.parse(JsonPath.read(body(sent), "$.lastTicket.dueAt"));
        assertEquals(Duration.ofDays(5), Duration.between(openedAt, dueAt));

        // 2) Outro usuário ainda não vê o agente; o revisor vê o ticket aberto com o arquivo .md.
        mvc.perform(get("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/tickets/v1?status=open").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].agent.instructions").value("# Prompt\nResponda sobre RH."))
                .andExpect(jsonPath("$[0].agent.instructionsFileName").value("assistente-rh.md"))
                .andExpect(jsonPath("$[0].agent.department").value("HR"));

        // 3) Só o revisor responde; "com condicionantes" exige as condições.
        answer(owner, ticketId, "APPROVED", null, null, false).andExpect(status().isForbidden());
        answer(reviewer, ticketId, "APPROVED_WITH_CONDITIONS", "Útil para a área.", " ", false)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CONDITIONS_REQUIRED"));
        answer(reviewer, ticketId, "APPROVED_WITH_CONDITIONS", "Útil para a área.", "Não usar com dados de clientes.", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("APPROVED_WITH_CONDITIONS"))
                .andExpect(jsonPath("$.opinion").value("Útil para a área."))
                .andExpect(jsonPath("$.conditions").value("Não usar com dados de clientes."))
                .andExpect(jsonPath("$.agent.status").value("APPROVED"));
        answer(reviewer, ticketId, "VETOED", "Mudei de ideia", null, false)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TICKET_ALREADY_ANSWERED"));

        // 4) Agora todos veem o agente, com as condicionantes, e a trilha diz quem pediu, quem respondeu e quando.
        mvc.perform(get("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lastTicket.conditions").value("Não usar com dados de clientes."));
        mvc.perform(get("/api/agents/v1/{id}/history", agentId).header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reviewer.name").value("Revisora"))
                .andExpect(jsonPath("$[0].answeredAt").isNotEmpty());
        mvc.perform(get("/api/tickets/v1?status=answered").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void shouldAllowEditAndNewReviewOnlyWhenReviewerPermits() throws Exception {
        MvcResult sent = sendAgent(owner, "Assistente de RH", "HR", modelId).andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer firstTicket = JsonPath.read(body(sent), "$.lastTicket.id");

        // Vetar exige o parecer (justificativa).
        answer(reviewer, firstTicket, "VETOED", " ", null, true)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("OPINION_REQUIRED"));
        answer(reviewer, firstTicket, "VETOED", "Remova o telefone pessoal.", null, true)
                .andExpect(jsonPath("$.agent.status").value("VETOED"))
                .andExpect(jsonPath("$.conditions").doesNotExist());

        // Nova revisão permitida: a dona edita e um novo ticket é aberto.
        MvcResult resent = editAgent(owner, agentId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andReturn();
        Integer secondTicket = JsonPath.read(body(resent), "$.lastTicket.id");
        assertNotEquals(firstTicket, secondTicket);

        // Vetado de novo, agora sem nova revisão: edição bloqueada. A trilha tem as duas solicitações, em ordem.
        answer(reviewer, secondTicket, "VETOED", "Finalidade não permitida.", null, false)
                .andExpect(jsonPath("$.allowResubmission").value(false));
        editAgent(owner, agentId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AGENT_NOT_EDITABLE"));
        editAgent(otherUser, agentId).andExpect(status().isNotFound());
        mvc.perform(get("/api/agents/v1/{id}/history", agentId).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(firstTicket))
                .andExpect(jsonPath("$[0].opinion").value("Remova o telefone pessoal."))
                .andExpect(jsonPath("$[1].opinion").value("Finalidade não permitida."));
        mvc.perform(get("/api/agents/v1/{id}/history", agentId).header(HttpHeaders.AUTHORIZATION, otherUser))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRequireNistReasonsToVeto() throws Exception {
        Integer toApprove = JsonPath.read(body(sendAgent(owner, "Um", "HR", modelId).andReturn()), "$.lastTicket.id");
        MvcResult sent = sendAgent(owner, "Dois", "HR", modelId).andReturn();
        String agentId = JsonPath.read(body(sent), "$.id");
        Integer toVeto = JsonPath.read(body(sent), "$.lastTicket.id");

        // No favorável, motivos e condicionantes não se aplicam e são descartados.
        answer(reviewer, toApprove, "APPROVED", List.of("PRIVACY"), null, "Ignorada", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons.length()").value(0))
                .andExpect(jsonPath("$.conditions").doesNotExist());

        // Vetar sem motivo ou com motivo fora da lista é recusado.
        answer(reviewer, toVeto, "VETOED", List.of(), "Dados de candidatos.", null, false)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        answer(reviewer, toVeto, "VETOED", List.of("QUALQUER"), "Dados de candidatos.", null, false)
                .andExpect(status().isBadRequest());
        answer(reviewer, toVeto, "VALIDATED", List.of(), null, null, false).andExpect(status().isBadRequest());

        // Com motivos: ficam no ticket, na ordem do NIST AI RMF, e a dona vê no agente.
        answer(reviewer, toVeto, "VETOED", List.of("FAIRNESS", "PRIVACY"), "Dados de candidatos.", null, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reasons[0]").value("PRIVACY"))
                .andExpect(jsonPath("$.reasons[1]").value("FAIRNESS"));
        mvc.perform(get("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.lastTicket.reasons.length()").value(2))
                .andExpect(jsonPath("$.lastTicket.reasons[0]").value("PRIVACY"));
    }

    @Test
    void shouldRequireMarkdownFileAndHomologatedModel() throws Exception {
        sendAgent(reviewer, "Assistente", "HR", modelId).andExpect(status().isForbidden());

        postAgent(owner, "{\"name\": \"\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.department").value("Escolha o departamento."))
                .andExpect(jsonPath("$.errors.instructionsFileName").value("Anexe o arquivo .md com as instruções do agente."))
                .andExpect(jsonPath("$.errors.modelId").exists());
        postAgent(owner, json("prompt.txt", "# Prompt", modelId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.instructionsFileName").value("O arquivo de instruções precisa ser .md (Markdown)."));

        // Documentação mínima: o arquivo precisa de um título em Markdown.
        postAgent(owner, json("prompt.md", "Responda sobre RH.", modelId))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("INSTRUCTIONS_WITHOUT_TITLE"));

        // Só modelos homologados: qualquer outro segue o fluxo corporativo, fora do Argus.
        postAgent(owner, json("prompt.md", "# Prompt", UUID.randomUUID().toString()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("MODEL_NOT_HOMOLOGATED"));
        postAgent(owner, json("PROMPT.MD", "# Prompt", modelId)).andExpect(status().isCreated());
    }

    @Test
    void shouldFlagTicketsAnsweredOrStillOpenAfterTheSla() throws Exception {
        Integer late = JsonPath.read(body(sendAgent(owner, "Atrasado", "HR", modelId).andReturn()), "$.lastTicket.id");
        Integer onTime = JsonPath.read(body(sendAgent(owner, "No prazo", "HR", modelId).andReturn()), "$.lastTicket.id");
        answer(reviewer, onTime, "APPROVED", null, null, false).andExpect(jsonPath("$.slaBreached").value(false));

        clock.advance(Duration.ofDays(5).plusMinutes(1));
        mvc.perform(get("/api/tickets/v1?status=open").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$[0].id").value(late))
                .andExpect(jsonPath("$[0].slaBreached").value(true));
        answer(reviewer, late, "APPROVED", null, null, false).andExpect(jsonPath("$.slaBreached").value(true));

        // Respondido fora do prazo continua marcado, mesmo depois (a sessão de 7 dias venceu: entra de novo).
        clock.advance(Duration.ofDays(30));
        reviewer = bearerFor(reviewerUser);
        mvc.perform(get("/api/tickets/v1?status=answered").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$[?(@.id == %d)].slaBreached".formatted(late)).value(true))
                .andExpect(jsonPath("$[?(@.id == %d)].slaBreached".formatted(onTime)).value(false));
    }

    // --- apoio ---

    private ResultActions editAgent(String as, String agentId) throws Exception {
        return mvc.perform(put("/api/agents/v1/{id}", agentId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(agentJson("Assistente de RH v2", "HR", modelId)));
    }

    private ResultActions postAgent(String as, String json) throws Exception {
        return mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String json(String fileName, String instructions, String modelId) {
        return """
                {"name": "Assistente", "description": "Tira dúvidas.", "department": "HR",
                 "instructions": "%s", "instructionsFileName": "%s", "modelId": "%s"}
                """.formatted(instructions, fileName, modelId);
    }
}
