package com.felipejaber.argus.infra.mail;

import java.time.Duration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.felipejaber.argus.application.auth.LoginCodeSender;
import com.felipejaber.argus.domain.user.User;

import lombok.extern.slf4j.Slf4j;

/**
 * Só para desenvolvimento, sem servidor de e-mail: o código do MFA aparece no console da aplicação. Nunca use em
 * produção (o perfil prod entrega por e-mail).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "argus.security.mfa.delivery", havingValue = "log", matchIfMissing = true)
public class LogLoginCodeSender implements LoginCodeSender {

    @Override
    public Delivery send(User user, String code, Duration validity) {
        log.warn("[MFA DEV] Código de acesso de {}: {} (vale {} min)", user.getEmail(), code, validity.toMinutes());
        return Delivery.LOG;
    }
}
