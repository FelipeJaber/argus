package com.felipejaber.argus.domain.aimodel;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.felipejaber.argus.domain.shared.BaseEntity;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Modelo de IA homologado pela empresa (ex.: OpenAI · GPT-5). A contratação ou POC de um modelo novo segue o fluxo
 * corporativo (arquitetura, segurança e orçamento), fora do Argus; aqui a governança só registra o resultado. Os
 * agentes só podem usar modelos desta lista.
 */
@Getter
@Entity
@Table(name = "ai_models", uniqueConstraints = @UniqueConstraint(name = "uk_ai_models_site_name",
        columnNames = {"site", "name"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiModel extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Provedor (ex.: OpenAI, Anthropic, Google). */
    @Column(nullable = false, length = 80)
    private String site;

    /** Nome do modelo (ex.: GPT-5, Claude Sonnet 5.5). */
    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 255)
    private String url;

    /** Uso homologado: para que o modelo está liberado e com quais cuidados. */
    @Column(nullable = false, length = 500)
    private String description;

    /** Processo corporativo que homologou o modelo (ex.: contrato, POC, parecer da arquitetura). */
    @Column(length = 120)
    private String reference;

    /** Quem registrou a homologação no Argus. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "registered_by_id", nullable = false, updatable = false)
    private User registeredBy;

    public AiModel(String site, String name, String url, String description, String reference, User registeredBy) {
        this.site = site.trim();
        this.name = name.trim();
        this.url = blankToNull(url);
        this.description = description.trim();
        this.reference = blankToNull(reference);
        this.registeredBy = Objects.requireNonNull(registeredBy);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
