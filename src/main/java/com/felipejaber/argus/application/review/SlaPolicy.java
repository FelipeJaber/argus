package com.felipejaber.argus.application.review;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Prazo de resposta (SLA) dos tickets de revisão, em dias corridos ({@code argus.review.sla-days}, padrão 5). Cada
 * ticket guarda o prazo calculado na abertura: mudar o SLA vale para os tickets novos.
 */
@Component
public class SlaPolicy {

    private final int days;

    public SlaPolicy(@Value("${argus.review.sla-days:5}") int days) {
        if (days < 1) {
            throw new IllegalArgumentException("argus.review.sla-days precisa ser pelo menos 1");
        }
        this.days = days;
    }

    public int days() {
        return days;
    }

    public Duration duration() {
        return Duration.ofDays(days);
    }
}
