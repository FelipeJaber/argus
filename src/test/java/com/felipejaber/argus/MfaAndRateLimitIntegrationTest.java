package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.application.auth.LoginCodeSender;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.audit.AuditEvent;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;
import com.jayway.jsonpath.JsonPath;

/**
 * Segundo fator (código de 6 dígitos por e-mail) e limite de requisições por IP nas rotas de autenticação. Cada
 * teste usa um IP próprio: o limite vale por IP e por minuto.
 */
@TestPropertySource(properties = {"argus.security.mfa.enabled=true", "argus.security.rate-limit.per-minute=5"})
public class MfaAndRateLimitIntegrationTest extends IntegrationTestBase {

    @Autowired
    private CapturedCodes codes;

    @Test
    void shouldOpenSessionOnlyAfterTheEmailedCode() throws Exception {
        User user = createUser("Marya", Role.USER);
        String ip = "10.0.0.1";

        // Senha certa: ainda sem tokens; o código vai para o e-mail.
        MvcResult first = login(ip, user.getEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.sentTo").value("ma***@teste.local"))
                .andExpect(jsonPath("$.delivery").value("LOG"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn();
        assertNull(first.getResponse().getCookie(COOKIE));
        String challenge = JsonPath.read(body(first), "$.challengeId");
        String code = codes.get(user.getEmail());
        assertNotNull(code);

        verify(ip, challenge, wrong(code))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_MFA_CODE"));
        MvcResult done = verify(ip, challenge, code)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(user.getEmail()))
                .andReturn();
        mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(done))).andExpect(status().isOk());
        refreshCookie(done);

        // O código vale uma vez só.
        verify(ip, challenge, code)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_CODE_EXPIRED"));
        assertNotNull(users.findById(user.getId()).orElseThrow().getLastLoginAt());
        assertTrue(auditEvents.findAll().stream().map(AuditEvent::getAction)
                .toList().containsAll(java.util.List.of(AuditAction.MFA_FAILED, AuditAction.LOGIN_SUCCEEDED)));
    }

    @Test
    void shouldExpireTheCodeAndNotSendItForWrongPasswords() throws Exception {
        User user = createUser("Teo", Role.REVIEWER);
        String ip = "10.0.0.2";

        login(ip, user.getEmail(), "senha-errada")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertNull(codes.get(user.getEmail()));

        String challenge = JsonPath.read(body(login(ip, user.getEmail(), PASSWORD).andReturn()), "$.challengeId");
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        verify(ip, challenge, codes.get(user.getEmail()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_CODE_EXPIRED"));
        verify(ip, challenge, "12ab")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.code").value("O código tem 6 dígitos."));
    }

    @Test
    void shouldLockTheAccountAfterTooManyWrongCodes() throws Exception {
        User user = createUser("Lia", Role.USER);
        String ip = "10.0.0.3";
        String challenge = JsonPath.read(body(login(ip, user.getEmail(), PASSWORD).andReturn()), "$.challengeId");
        String code = codes.get(user.getEmail());

        // argus.security.max-failed-logins=3 no perfil de teste: códigos errados contam para o bloqueio da conta.
        verify(ip, challenge, wrong(code)).andExpect(status().isUnauthorized());
        verify(ip, challenge, wrong(code)).andExpect(status().isUnauthorized());
        verify(ip, challenge, wrong(code))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        verify("10.0.0.4", challenge, code).andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldLimitAuthenticationRequestsPerIp() throws Exception {
        User user = createUser("Rui", Role.USER);
        for (int i = 0; i < 5; i++) {
            login("10.0.1.1", "ninguem@teste.local", "qualquer1").andExpect(status().isUnauthorized());
        }
        login("10.0.1.1", user.getEmail(), PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));

        // Outro IP não é afetado, e depois de um minuto o primeiro volta a entrar.
        login("10.0.1.2", user.getEmail(), PASSWORD).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(61));
        login("10.0.1.1", user.getEmail(), PASSWORD).andExpect(status().isOk());
        // Rotas que não conferem senha nem código não entram no limite.
        for (int i = 0; i < 8; i++) {
            mvc.perform(post("/api/auth/v1/refresh").with(from("10.0.1.3"))).andExpect(status().isUnauthorized());
        }
    }

    // --- apoio ---

    private ResultActions login(String ip, String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/v1/login").with(from(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)));
    }

    private ResultActions verify(String ip, String challenge, String code) throws Exception {
        return mvc.perform(post("/api/auth/v1/login/verify").with(from(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"challengeId\": \"%s\", \"code\": \"%s\"}".formatted(challenge, code)));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    /** Um código de 6 dígitos diferente do certo. */
    private static String wrong(String code) {
        return "%06d".formatted((Integer.parseInt(code) + 1) % 1_000_000);
    }

    /** Guarda o último código enviado para cada e-mail, no lugar do e-mail de verdade. */
    static class CapturedCodes implements LoginCodeSender {

        private final Map<String, String> last = new ConcurrentHashMap<>();

        @Override
        public Delivery send(User user, String code, Duration validity) {
            last.put(user.getEmail(), code);
            return Delivery.LOG;
        }

        String get(String email) {
            return last.get(email);
        }
    }

    @TestConfiguration
    static class CaptureConfig {

        @Bean
        @Primary
        CapturedCodes capturedCodes() {
            return new CapturedCodes();
        }
    }
}
