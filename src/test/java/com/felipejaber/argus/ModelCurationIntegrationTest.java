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

/** Curadoria dos sites/modelos: o usuário propõe, o revisor valida ou veta e só os validados entram nos agentes. */
public class ModelCurationIntegrationTest extends IntegrationTestBase {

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
    void shouldReleaseProposedModelOnlyAfterValidation() throws Exception {
        proposeModel(reviewer, "OpenAI", "GPT-5").andExpect(status().isForbidden());

        // 1) Usuária propõe: o modelo fica em revisão e abre um ticket.
        MvcResult proposed = proposeModel(owner, "OpenAI", "GPT-5")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.owner.name").value("Dona"))
                .andExpect(jsonPath("$.description").value("Resumos dos relatórios da área."))
                .andExpect(jsonPath("$.lastTicket.id").isNumber())
                .andReturn();
        String modelId = JsonPath.read(body(proposed), "$.id");
        Integer ticketId = JsonPath.read(body(proposed), "$.lastTicket.id");

        // 2) Ainda não pode ser usado nos agentes e só a dona e os revisores enxergam.
        sendAgent(owner, modelId)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("MODEL_NOT_AVAILABLE"));
        models(otherUser).andExpect(jsonPath("$.length()").value(0));
        models(owner).andExpect(jsonPath("$.length()").value(1));
        models(reviewer).andExpect(jsonPath("$.length()").value(1));

        // 3) O ticket aparece na fila de modelos (e não na de agentes); a dona vê o dela, a outra usuária não.
        tickets(reviewer, "open", "model")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("MODEL"))
                .andExpect(jsonPath("$[0].model.site").value("OpenAI"))
                .andExpect(jsonPath("$[0].model.description").value("Resumos dos relatórios da área."))
                .andExpect(jsonPath("$[0].agent").doesNotExist());
        tickets(reviewer, "open", "agent").andExpect(jsonPath("$.length()").value(0));
        tickets(owner, "open", "model").andExpect(jsonPath("$.length()").value(1));
        tickets(otherUser, "open", "model").andExpect(jsonPath("$.length()").value(0));

        // 4) Validado com ressalvas: liberado para todos e disponível para os agentes.
        answer(owner, ticketId, "VALIDATED", null, null, false).andExpect(status().isForbidden());
        answer(reviewer, ticketId, "VALIDATED", "Plano corporativo.", "Não envie dados de clientes.", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model.status").value("VALIDATED"));
        models(otherUser)
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].lastTicket.reservations").value("Não envie dados de clientes."));
        sendAgent(owner, modelId).andExpect(status().isCreated());
    }

    @Test
    void shouldAllowNewProposalOnlyWhenReviewerPermits() throws Exception {
        MvcResult proposed = proposeModel(owner, "ChatLivre", "ChatLivre 4").andReturn();
        String modelId = JsonPath.read(body(proposed), "$.id");
        Integer firstTicket = JsonPath.read(body(proposed), "$.lastTicket.id");

        // Vetar exige explicação; vetado, o modelo some para os outros usuários.
        answer(reviewer, firstTicket, "VETOED", null, null, true)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("EXPLANATION_REQUIRED"));
        answer(reviewer, firstTicket, "VETOED", "Os termos permitem treinar com os dados enviados.", null, true)
                .andExpect(jsonPath("$.model.status").value("VETOED"));
        models(otherUser).andExpect(jsonPath("$.length()").value(0));

        // Nova revisão permitida: a dona edita e um novo ticket é aberto.
        MvcResult resent = editModel(owner, modelId, "ChatLivre", "ChatLivre 4 Empresarial")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.name").value("ChatLivre 4 Empresarial"))
                .andReturn();
        Integer secondTicket = JsonPath.read(body(resent), "$.lastTicket.id");
        assertNotEquals(firstTicket, secondTicket);

        // Vetado de novo, sem nova revisão: edição bloqueada; outra usuária nem encontra o modelo.
        answer(reviewer, secondTicket, "VETOED", "Mesmo problema nos termos.", null, false);
        editModel(owner, modelId, "ChatLivre", "ChatLivre 5")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_NOT_EDITABLE"));
        editModel(otherUser, modelId, "ChatLivre", "ChatLivre 5").andExpect(status().isNotFound());
        tickets(reviewer, "answered", "model").andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void shouldRejectDuplicatesAndMissingFields() throws Exception {
        proposeModel(owner, "OpenAI", "GPT-5").andExpect(status().isCreated());
        proposeModel(otherUser, "openai", "gpt-5")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_ALREADY_EXISTS"));

        mvc.perform(post("/api/models/v1").header(HttpHeaders.AUTHORIZATION, owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"site\": \"Google\", \"name\": \"Gemini\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.description").exists());
        tickets(reviewer, "open", "qualquer").andExpect(status().isBadRequest());
    }

    @Test
    void shouldRemoveOnlyModelsNotInUse() throws Exception {
        String used = approvedModel(owner, reviewer, "Anthropic", "Claude Sonnet 5.5");
        String unused = approvedModel(owner, reviewer, "Google", "Gemini 2.5 Pro");
        sendAgent(owner, used).andExpect(status().isCreated());

        mvc.perform(delete("/api/models/v1/{id}", unused).header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/models/v1/{id}", used).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_IN_USE"));
        // Removido junto com o histórico de tickets dele.
        mvc.perform(delete("/api/models/v1/{id}", unused).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isNoContent());
        models(reviewer).andExpect(jsonPath("$.length()").value(1));
        tickets(reviewer, "answered", "model").andExpect(jsonPath("$.length()").value(1));
    }

    // --- apoio ---

    private ResultActions models(String as) throws Exception {
        return mvc.perform(get("/api/models/v1").header(HttpHeaders.AUTHORIZATION, as)).andExpect(status().isOk());
    }

    private ResultActions tickets(String as, String status, String type) throws Exception {
        return mvc.perform(get("/api/tickets/v1?status={status}&type={type}", status, type)
                .header(HttpHeaders.AUTHORIZATION, as));
    }

    private ResultActions editModel(String as, String modelId, String site, String name) throws Exception {
        return mvc.perform(put("/api/models/v1/{id}", modelId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content(modelJson(site, name, "Rascunhos de posts com o plano empresarial.")));
    }

    private ResultActions sendAgent(String as, String modelId) throws Exception {
        return mvc.perform(post("/api/agents/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"name": "Resumidor", "description": "Resume relatórios.",
                         "instructions": "# Prompt\\nResuma.", "modelId": "%s"}
                        """.formatted(modelId)));
    }
}
