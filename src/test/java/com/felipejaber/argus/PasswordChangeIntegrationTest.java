package com.felipejaber.argus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.felipejaber.argus.domain.auth.AuthSession;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.user.Role;
import com.felipejaber.argus.domain.user.User;

/** Tela de configurações: cada pessoa troca a própria senha, em qualquer perfil. */
public class PasswordChangeIntegrationTest extends IntegrationTestBase {

    @Test
    void shouldChangeOwnPasswordInEveryProfileAndEndOtherSessions() throws Exception {
        for (Role role : Role.values()) {
            User user = createUser("Pessoa" + role.name(), role);
            MvcResult phone = login(user.getEmail(), PASSWORD).andReturn();
            String notebook = bearerFor(user);

            changePassword(notebook, PASSWORD, "NovaSenha123").andExpect(status().isNoContent());

            // A sessão que trocou continua; as outras caem, inclusive o refresh token delas.
            mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, notebook)).andExpect(status().isOk());
            mvc.perform(get("/api/auth/v1/me").header(HttpHeaders.AUTHORIZATION, bearer(phone)))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post("/api/auth/v1/refresh").cookie(refreshCookie(phone))).andExpect(status().isUnauthorized());

            login(user.getEmail(), PASSWORD).andExpect(status().isUnauthorized());
            login(user.getEmail(), "NovaSenha123").andExpect(status().isOk());
        }
        assertEquals(List.of(RevocationReason.PASSWORD_CHANGED), sessions.findAll().stream()
                .filter(s -> s.getRevokedAt() != null).map(AuthSession::getRevokedReason).distinct().toList());
    }

    @Test
    void shouldRequireTheRightCurrentPasswordAndLockAfterTooManyMisses() throws Exception {
        User user = createUser("Lia", Role.USER);
        String token = bearerFor(user);

        for (int i = 0; i < 3; i++) { // argus.security.max-failed-logins=3 no perfil de teste
            changePassword(token, "senha-errada1", "NovaSenha123")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        }
        changePassword(token, PASSWORD, "NovaSenha123")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
        login(user.getEmail(), PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void shouldValidateTheNewPassword() throws Exception {
        String token = bearerFor(createUser("Teo", Role.REVIEWER));

        changePassword(token, PASSWORD, "curta1")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").value("A senha precisa ter de 8 a 72 caracteres."));
        changePassword(token, PASSWORD, "somenteletras")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").value("A senha precisa ter letras e números."));
        changePassword(token, "", "NovaSenha123")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").value("Informe a senha atual."));
        changePassword(token, PASSWORD, PASSWORD)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SAME_PASSWORD"));
        changePassword(null, PASSWORD, "NovaSenha123").andExpect(status().isUnauthorized());
    }

    private ResultActions changePassword(String as, String current, String next) throws Exception {
        var request = post("/api/auth/v1/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\": \"%s\", \"newPassword\": \"%s\"}".formatted(current, next));
        return mvc.perform(as == null ? request : request.header(HttpHeaders.AUTHORIZATION, as));
    }
}
