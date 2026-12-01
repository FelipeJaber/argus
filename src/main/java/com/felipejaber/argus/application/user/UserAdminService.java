package com.felipejaber.argus.application.user;

import java.util.List;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.auth.AuthService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.UserRequest;
import com.felipejaber.argus.presentation.dtos.UserResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Gestão dos cadastros pelo administrador. Encerrar um cadastro não apaga nada: a conta fica inativa (não entra
 * mais e perde as sessões na hora) e os agentes, modelos e tickets dela continuam no histórico. Pode ser reativada.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;

    @Transactional(readOnly = true)
    public List<UserResponse> list() {
        return users.findAllByOrderByNameAsc().stream().map(UserResponse::from).toList();
    }

    @Transactional
    public UserResponse create(UserRequest request, CurrentUser me) {
        String email = User.normalizeEmail(request.email());
        users.findByEmail(email).ifPresent(existing -> {
            throw BusinessException.conflict("EMAIL_ALREADY_EXISTS", existing.isActive()
                    ? "Já existe um cadastro com este e-mail."
                    : "Este e-mail é de um cadastro encerrado. Reative-o na aba Encerrados.");
        });
        // saveAndFlush: a data de cadastro (@CreationTimestamp) só é preenchida quando o INSERT é executado.
        User user = users.saveAndFlush(new User(request.name(), email, passwordEncoder.encode(request.password()),
                request.role()));
        log.info("User {} ({}) created by admin {}", user.getId(), user.getRole(), me.id());
        return UserResponse.from(user);
    }

    /** Encerra o cadastro: a conta não entra mais e as sessões abertas caem na hora. */
    @Transactional
    public UserResponse deactivate(UUID id, CurrentUser me) {
        if (id.equals(me.id())) {
            throw BusinessException.unprocessable("CANNOT_DEACTIVATE_SELF",
                    "Você não pode encerrar o seu próprio cadastro.");
        }
        User user = find(id);
        user.deactivate();
        authService.revokeAllSessions(id, RevocationReason.USER_DEACTIVATED);
        log.info("User {} deactivated by admin {}", id, me.id());
        return UserResponse.from(user);
    }

    /** Reativa um cadastro encerrado: a pessoa volta a entrar com a mesma senha. */
    @Transactional
    public UserResponse activate(UUID id, CurrentUser me) {
        User user = find(id);
        user.activate();
        log.info("User {} reactivated by admin {}", id, me.id());
        return UserResponse.from(user);
    }

    private User find(UUID id) {
        return users.findById(id).orElseThrow(() -> BusinessException.notFound("Usuário"));
    }
}
