package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditEvent;
import com.felipejaber.argus.domain.user.Role;

/**
 * Modelos homologados: usuários não pedem modelos novos pelo Argus (isso segue o fluxo corporativo); a governança
 * registra os homologados e só eles podem ser usados nos agentes.
 */
public class HomologatedModelsIntegrationTest extends IntegrationTestBase {

    private String user;
    private String reviewer;
    private String admin;

    @BeforeEach
    void setUp() throws Exception {
        user = bearerFor(createUser("Dona", Role.USER));
        reviewer = bearerFor(createUser("Revisora", Role.REVIEWER));
        admin = bearerFor(createUser("Ada", Role.ADMIN));
    }

    @Test
    void shouldLetOnlyGovernanceRegisterHomologatedModels() throws Exception {
        registerModel(user, "OpenAI", "GPT-5")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        registerModel(admin, "OpenAI", "GPT-5").andExpect(status().isForbidden());

        registerModel(reviewer, "OpenAI", "GPT-5")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.site").value("OpenAI"))
                .andExpect(jsonPath("$.reference").value("POC-2026-01"))
                .andExpect(jsonPath("$.registeredBy.name").value("Revisora"))
                .andExpect(jsonPath("$.agents").value(0));
        registerModel(reviewer, "openai", "gpt-5")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_ALREADY_EXISTS"));

        // Todo usuário vê a lista de homologados (não há "minhas propostas").
        mvc.perform(get("/api/models/v1").header(HttpHeaders.AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("GPT-5"));
    }

    @Test
    void shouldValidateRegistration() throws Exception {
        mvc.perform(post("/api/models/v1").header(HttpHeaders.AUTHORIZATION, reviewer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"site\": \"OpenAI\", \"name\": \"GPT-5\", \"url\": \"chatgpt.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.description").value("Descreva o uso homologado."))
                .andExpect(jsonPath("$.errors.url").value("Informe um endereço começando com http:// ou https://"));
    }

    @Test
    void shouldCountUsageAndRemoveOnlyUnusedModels() throws Exception {
        String used = registeredModel(reviewer, "Anthropic", "Claude Sonnet 5.5");
        String unused = registeredModel(reviewer, "Google", "Gemini 2.5 Pro");
        sendAgent(user, "Assistente de RH", "HR", used).andExpect(status().isCreated());

        mvc.perform(get("/api/models/v1").header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(jsonPath("$[0].name").value("Claude Sonnet 5.5"))
                .andExpect(jsonPath("$[0].agents").value(1))
                .andExpect(jsonPath("$[1].agents").value(0));

        mvc.perform(delete("/api/models/v1/{id}", unused).header(HttpHeaders.AUTHORIZATION, user))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/models/v1/{id}", used).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODEL_IN_USE"));
        mvc.perform(delete("/api/models/v1/{id}", unused).header(HttpHeaders.AUTHORIZATION, reviewer))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/models/v1").header(HttpHeaders.AUTHORIZATION, user))
                .andExpect(jsonPath("$.length()").value(1));

        // Registro e retirada ficam na trilha de auditoria, com quem fez.
        List<AuditEvent> events = auditEvents.findAll().stream()
                .filter(e -> e.getAction().category() == AuditAction.Category.MODELS)
                .sorted(Comparator.comparing(AuditEvent::getId))
                .toList();
        assertEquals(List.of(AuditAction.MODEL_REGISTERED, AuditAction.MODEL_REGISTERED, AuditAction.MODEL_REMOVED),
                events.stream().map(AuditEvent::getAction).toList());
        assertEquals("Revisora", events.get(2).getActorName());
        assertEquals("Modelo Gemini 2.5 Pro (Google)", events.get(2).getTarget());
    }
}
