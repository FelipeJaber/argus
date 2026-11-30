package com.felipejaber.argus.domain.aimodel;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import com.felipejaber.argus.domain.shared.BaseEntity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Modelo de IA permitido, com o site onde ele é usado (ex.: OpenAI · GPT-5 · https://chatgpt.com). */
@Getter
@Entity
@Table(name = "ai_models", uniqueConstraints = @UniqueConstraint(name = "uk_ai_models_site_name",
        columnNames = {"site", "name"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiModel extends BaseEntity {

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

    public AiModel(String site, String name, String url) {
        this.site = site.trim();
        this.name = name.trim();
        this.url = url == null || url.isBlank() ? null : url.trim();
    }
}
