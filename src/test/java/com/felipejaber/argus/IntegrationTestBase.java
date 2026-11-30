package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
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
