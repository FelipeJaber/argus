package com.felipejaber.argus.infra.mail;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.felipejaber.argus.application.auth.LoginCodeSender;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.exception.BusinessException.Kind;
import com.felipejaber.argus.domain.user.User;

import lombok.extern.slf4j.Slf4j;

/** Código do MFA por e-mail (SMTP configurado em {@code spring.mail.*}; no docker compose, o Mailpit). */
@Slf4j
@Component
@ConditionalOnProperty(name = "argus.security.mfa.delivery", havingValue = "email")
public class EmailLoginCodeSender implements LoginCodeSender {

    private final JavaMailSender mailSender;
    private final String from;

    public EmailLoginCodeSender(JavaMailSender mailSender, @Value("${argus.mail.from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public Delivery send(User user, String code, Duration validity) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getEmail());
        message.setSubject("Argus: seu código de acesso é " + code);
        message.setText("""
                Olá, %s.

                Seu código de acesso ao Argus é: %s

                Ele vale por %d minutos e só pode ser usado uma vez. Se não foi você que tentou entrar, troque a sua
                senha e avise o administrador do Argus.
                """.formatted(user.getName(), code, validity.toMinutes()));
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Could not send the login code to user {}", user.getId(), e);
            throw new BusinessException(Kind.SERVICE_UNAVAILABLE, "MAIL_UNAVAILABLE",
                    "Não foi possível enviar o código por e-mail. Tente novamente em instantes.");
        }
        return Delivery.EMAIL;
    }
}
