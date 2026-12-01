package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.AuthSessionRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.jayway.jsonpath.JsonPath;

/** Base dos testes de integração: contexto completo, H2 em memória e MockMvc com a cadeia de segurança real. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTestBase.TestConfig.class)
public abstract class IntegrationTestBase {

    protected static final String PASSWORD = "Senha@Teste1";
    protected static final String COOKIE = "argus_refresh";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected UserRepository users;

    @Autowired
    protected AuthSessionRepository sessions;

    @Autowired
    protected MutableClock clock;

    @Autowired
    private ReviewTicketRepository tickets;

    @Autowired
    private AgentRepository agents;

    @Autowired
    private AiModelRepository models;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        tickets.deleteAll();
        agents.deleteAll();
        models.deleteAll();
        sessions.deleteAll();
        users.deleteAll();
        clock.reset();
    }

    protected User createUser(String name, Role role) {
        String email = name.toLowerCase() + "@teste.local";
        return users.save(new User(name, email, passwordEncoder.encode(PASSWORD), role));
    }

    protected ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/v1/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)));
    }

    /** Faz login e devolve o header Authorization pronto. */
    protected String bearerFor(User user) throws Exception {
        return bearer(login(user.getEmail(), PASSWORD).andReturn());
    }

    protected static String bearer(MvcResult result) throws Exception {
        return "Bearer " + JsonPath.read(body(result), "$.accessToken");
    }

    protected static String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    protected static Cookie refreshCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(COOKIE);
        assertNotNull(cookie, "resposta sem o cookie do refresh token");
        return new Cookie(COOKIE, cookie.getValue());
    }

    // --- curadoria (agentes e sites/modelos) ---

    protected ResultActions proposeModel(String as, String site, String name) throws Exception {
        return mvc.perform(post("/api/models/v1").header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content(modelJson(site, name, "Resumos dos relatórios da área.")));
    }

    protected static String modelJson(String site, String name, String description) {
        return """
                {"site": "%s", "name": "%s", "url": "https://exemplo.com", "description": "%s"}
                """.formatted(site, name, description);
    }

    /** Proposto por {@code owner} e validado por {@code reviewer}: pronto para ser usado nos agentes. */
    protected String approvedModel(String owner, String reviewer, String site, String name) throws Exception {
        MvcResult proposed = proposeModel(owner, site, name).andExpect(status().isCreated()).andReturn();
        Integer ticketId = JsonPath.read(body(proposed), "$.lastTicket.id");
        answer(reviewer, ticketId, "VALIDATED", null, null, false).andExpect(status().isOk());
        return JsonPath.read(body(proposed), "$.id");
    }

    /** Nos testes que não tratam dos motivos, o veto vai com "Outro" (é preciso marcar pelo menos um). */
    protected ResultActions answer(String as, Integer ticketId, String decision, String explanation,
            String reservations, boolean allowResubmission) throws Exception {
        List<String> reasons = "VETOED".equals(decision) ? List.of("OTHER") : List.of();
        return answer(as, ticketId, decision, reasons, explanation, reservations, allowResubmission);
    }

    protected ResultActions answer(String as, Integer ticketId, String decision, List<String> reasons,
            String explanation, String reservations, boolean allowResubmission) throws Exception {
        String reasonsJson = reasons.stream().map(IntegrationTestBase::quote).collect(Collectors.joining(", "));
        return mvc.perform(post("/api/tickets/v1/{id}/answer", ticketId).header(HttpHeaders.AUTHORIZATION, as)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"decision": "%s", "reasons": [%s], "explanation": %s, "reservations": %s,
                         "allowResubmission": %s}
                        """.formatted(decision, reasonsJson, quote(explanation), quote(reservations),
                        allowResubmission)));
    }

    protected static String quote(String text) {
        return text == null ? "null" : "\"" + text + "\"";
    }

    protected static String id(ResultActions result) throws Exception {
        return JsonPath.read(body(result.andReturn()), "$.id");
    }

    /** Relógio controlável para testar bloqueio e janelas de tempo sem esperar. */
    public static class MutableClock extends Clock {

        private Instant now = Instant.now();

        public void advance(Duration duration) {
            now = now.plus(duration);
        }

        void reset() {
            now = Instant.now();
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    /**
     * Endpoint só de teste para provar que a role do token chega ao {@code @PreAuthorize}
     * (registrado pela varredura de componentes, que alcança esta classe aninhada da base).
     */
    @RestController
    static class RoleProbeController {

        @GetMapping("/api/test/reviewer-only")
        @PreAuthorize("hasRole('REVIEWER')")
        public String reviewerOnly() {
            return "ok";
        }
    }
}
