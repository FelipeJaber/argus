package com.felipejaber.argus.domain.aimodel;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.felipejaber.argus.domain.review.ReviewableAsset;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Modelo de IA com o site onde ele é usado (ex.: OpenAI · GPT-5 · https://chatgpt.com). Um usuário propõe, a
 * proposta abre um ticket de revisão e, depois de validado, o modelo pode ser usado nos agentes de todos.
 */
@Getter
@Entity
@Table(name = "ai_models", uniqueConstraints = @UniqueConstraint(name = "uk_ai_models_site_name",
        columnNames = {"site", "name"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiModel extends ReviewableAsset {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Site/provedor (ex.: OpenAI, Anthropic, Google). */
    @Column(nullable = false, length = 80)
    private String site;

    /** Nome do modelo (ex.: GPT-5, Claude Sonnet 5.5). */
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 255)
    private String url;

    /** Para que a área quer usar o modelo (o contexto de uso que o revisor avalia). */
    @Column(nullable = false, length = 500)
    private String description;

    public AiModel(String site, String name, String url, String description, User owner) {
        super(owner);
        apply(site, name, url, description);
    }

    /** Edição de uma proposta vetada (só se o revisor permitiu): volta para revisão com um novo ticket. */
    public void resubmit(String site, String name, String url, String description) {
        reopenForReview("MODEL_NOT_EDITABLE",
                "Este modelo não pode ser editado: só propostas vetadas com nova revisão permitida.");
        apply(site, name, url, description);
    }

    private void apply(String site, String name, String url, String description) {
        this.site = site.trim();
        this.name = name.trim();
        this.url = url == null || url.isBlank() ? null : url.trim();
        this.description = description.trim();
    }
}
