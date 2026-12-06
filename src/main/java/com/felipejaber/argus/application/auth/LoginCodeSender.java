package com.felipejaber.argus.application.auth;

import java.time.Duration;

import com.felipejaber.argus.domain.user.User;

/** Entrega o código do segundo fator (MFA) para a pessoa. */
public interface LoginCodeSender {

    /** Como o código foi entregue: por e-mail ou, só em desenvolvimento, no log da aplicação. */
    enum Delivery { EMAIL, LOG }

    Delivery send(User user, String code, Duration validity);
}
