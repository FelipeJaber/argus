package com.felipejaber.argus.application.user;

import java.util.List;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.felipejaber.argus.application.audit.AuditService;
import com.felipejaber.argus.application.auth.AuthService;
import com.felipejaber.argus.application.shared.CurrentUser;
import com.felipejaber.argus.domain.audit.AuditAction;
import com.felipejaber.argus.domain.auth.RevocationReason;
import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.user.User;
import com.felipejaber.argus.infra.persistence.AgentRepository;
import com.felipejaber.argus.infra.persistence.AiModelRepository;
import com.felipejaber.argus.infra.persistence.LoginChallengeRepository;
import com.felipejaber.argus.infra.persistence.ReviewTicketRepository;
import com.felipejaber.argus.infra.persistence.UserRepository;
import com.felipejaber.argus.presentation.dtos.UserRequest;
import com.felipejaber.argus.presentation.dtos.UserResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Gestão dos cadastros pelo administrador. Encerrar um cadastro não apaga nada: a conta fica inativa (não entra
 * mais e perde as sessões na hora) e os agentes e pareceres dela continuam no histórico. Pode ser reativada.
 * Para sanear a base, um cadastro que nunca entrou e não tem histórico pode ser excluído de vez.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository users;
    private final AgentRepository agents;
    private final ReviewTicketRepository tickets;
    private final AiModelRepository models;
    private final LoginChallengeRepository challenges;
    private final PasswordEncoder passwordEncoder;
    private final AuthService authService;
    private final AuditService audit;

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
        audit.record(AuditAction.USER_CREATED, me, target(user), "Perfil " + user.getRole() + ".");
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
        audit.record(AuditAction.USER_DEACTIVATED, me, target(user), "Acesso encerrado; sessões abertas derrubadas.");
        log.info("User {} deactivated by admin {}", id, me.id());
        return UserResponse.from(user);
    }

    /** Reativa um cadastro encerrado: a pessoa volta a entrar com a mesma senha. */
    @Transactional
    public UserResponse activate(UUID id, CurrentUser me) {
        User user = find(id);
        user.activate();
        audit.record(AuditAction.USER_ACTIVATED, me, target(user), "Acesso reativado.");
        log.info("User {} reactivated by admin {}", id, me.id());
        return UserResponse.from(user);
    }

    /**
     * Saneamento da base: exclui de vez um cadastro que nunca entrou e não tem histórico (agentes, pareceres ou
     * modelos registrados). Quem já usou o Argus é encerrado, não excluído, para a trilha continuar completa.
     */
    @Transactional
    public void delete(UUID id, CurrentUser me) {
        if (id.equals(me.id())) {
            throw BusinessException.unprocessable("CANNOT_DELETE_SELF", "Você não pode excluir o seu próprio cadastro.");
        }
        User user = find(id);
        boolean hasHistory = user.getLastLoginAt() != null || agents.existsByOwnerId(id)
                || tickets.existsByReviewerId(id) || models.existsByRegisteredById(id);
        if (hasHistory) {
            throw BusinessException.conflict("USER_HAS_HISTORY",
                    "Este cadastro já tem histórico no Argus. Encerre o cadastro em vez de excluir.");
        }
        challenges.deleteByUserId(id);
        users.delete(user);
        audit.record(AuditAction.USER_DELETED, me, target(user),
                "Cadastro sem nenhum acesso excluído (saneamento da base).");
        log.info("User {} deleted by admin {} (never logged in)", id, me.id());
    }

    private static String target(User user) {
        return "Usuário %s (%s)".formatted(user.getName(), user.getEmail());
    }

    private User find(UUID id) {
        return users.findById(id).orElseThrow(() -> BusinessException.notFound("Usuário"));
    }
}
