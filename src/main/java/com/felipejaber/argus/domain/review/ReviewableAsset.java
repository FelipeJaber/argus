package com.felipejaber.argus.domain.review;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

import com.felipejaber.argus.domain.exception.BusinessException;
import com.felipejaber.argus.domain.shared.BaseEntity;
import com.felipejaber.argus.domain.user.User;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Ativo que passa pela curadoria (agente ou site/modelo): quem enviou, a situação na revisão e se o dono pode
 * editar e reenviar depois de um veto. Cada envio abre um {@link ReviewTicket}.
 */
@Getter
@MappedSuperclass
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public abstract class ReviewableAsset extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false, updatable = false)
    private User owner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReviewStatus status;

    /** Definido pelo revisor ao vetar: o dono pode editar e enviar para nova revisão? */
    @Column(name = "resubmission_allowed", nullable = false)
    private boolean resubmissionAllowed;

    protected ReviewableAsset(User owner) {
        this.owner = Objects.requireNonNull(owner);
        this.status = ReviewStatus.IN_REVIEW;
    }

    public abstract UUID getId();

    public boolean isOwnedBy(UUID userId) {
        return owner.getId().equals(userId);
    }

    public boolean isValidated() {
        return status == ReviewStatus.VALIDATED;
    }

    /** Usado pelo {@link ReviewTicket} quando o revisor valida. */
    public void markValidated() {
        this.status = ReviewStatus.VALIDATED;
        this.resubmissionAllowed = false;
    }

    /** Usado pelo {@link ReviewTicket} quando o revisor veta. */
    public void markVetoed(boolean allowResubmission) {
        this.status = ReviewStatus.VETOED;
        this.resubmissionAllowed = allowResubmission;
    }

    /** Antes de editar e reenviar: só vetados com nova revisão permitida. O ativo volta para revisão. */
    protected void reopenForReview(String code, String message) {
        if (status != ReviewStatus.VETOED || !resubmissionAllowed) {
            throw BusinessException.conflict(code, message);
        }
        this.status = ReviewStatus.IN_REVIEW;
        this.resubmissionAllowed = false;
    }
}
