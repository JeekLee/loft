package com.jeeklee.loft.studio.domain.model.application;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.Reason;
import com.jeeklee.loft.studio.domain.model.common.StudioIntro;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A user's application for a studio: {@link ApplicationStatus#PENDING} until an admin approves (a studio is
 * allocated) or rejects it (with a reason). There is no withdraw (ruling R8). At most one pending application per
 * user (partial unique index).
 *
 * @param decidedAt when an admin decided; null while pending
 * @param decidedBy the admin who decided; null while pending
 * @param rejectReason the reason shown to the applicant; set only when rejected
 * @param studioId the studio allocated on approval; set only when approved
 * @param version optimistic-lock version of the stored row; null until first saved
 */
@CheckReturnValue
public record StudioApplication(
        ApplicationId id,
        MemberId applicant,
        StudioName name,
        StudioIntro intro,
        ApplicationStatus status,
        Instant submittedAt,
        @Nullable Instant decidedAt,
        @Nullable MemberId decidedBy,
        @Nullable Reason rejectReason,
        @Nullable StudioId studioId,
        @Nullable Long version) {

    public StudioApplication {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(applicant, "applicant");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(intro, "intro");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(submittedAt, "submittedAt");
    }

    public static StudioApplication submit(
            ApplicationId id, MemberId applicant, StudioName name, StudioIntro intro, Instant now) {
        return new StudioApplication(
                id, applicant, name, intro, ApplicationStatus.PENDING, now, null, null, null, null, null);
    }

    /** Rebuilds a stored application (persistence adapters only). */
    public static StudioApplication restore(
            ApplicationId id,
            MemberId applicant,
            StudioName name,
            StudioIntro intro,
            ApplicationStatus status,
            Instant submittedAt,
            @Nullable Instant decidedAt,
            @Nullable MemberId decidedBy,
            @Nullable Reason rejectReason,
            @Nullable StudioId studioId,
            long version) {
        return new StudioApplication(
                id, applicant, name, intro, status, submittedAt, decidedAt, decidedBy, rejectReason, studioId, version);
    }

    public boolean pending() {
        return status == ApplicationStatus.PENDING;
    }

    /**
     * Approves: {@code studio} was allocated for it.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} unless pending
     */
    public StudioApplication approve(MemberId admin, StudioId studio, Instant now) {
        requirePending();
        return new StudioApplication(
                id, applicant, name, intro, ApplicationStatus.APPROVED, submittedAt, now, admin, null, studio, version);
    }

    /**
     * Rejects with a reason shown to the applicant.
     *
     * @throws com.jeeklee.loft.shared.exception.ConflictException {@code STU-013} unless pending
     */
    public StudioApplication reject(MemberId admin, Reason reason, Instant now) {
        requirePending();
        return new StudioApplication(
                id, applicant, name, intro, ApplicationStatus.REJECTED, submittedAt, now, admin, reason, null, version);
    }

    private void requirePending() {
        if (!pending()) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        }
    }
}
