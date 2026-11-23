package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.application.ApplicationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.studio_application}, converted by {@link StudioApplicationEntityMapper}. */
@Entity
@Table(name = "studio_application")
class StudioApplicationJpaEntity {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "applicant_id", nullable = false, length = 36, updatable = false)
    private String applicantId;

    @Column(name = "name", nullable = false, length = 20)
    private String name;

    @Column(name = "intro", nullable = false, length = 200)
    private String intro;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ApplicationStatus status;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "decided_at")
    private @Nullable Instant decidedAt;

    @Column(name = "decided_by", length = 36)
    private @Nullable String decidedBy;

    @Column(name = "reject_reason", length = 200)
    private @Nullable String rejectReason;

    @Column(name = "studio_id", length = 36)
    private @Nullable String studioId;

    @Version
    @Column(name = "version", nullable = false)
    private @Nullable Long version;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected StudioApplicationJpaEntity() {}

    @SuppressWarnings("TooManyParameters")
    StudioApplicationJpaEntity(
            String id,
            String applicantId,
            String name,
            String intro,
            ApplicationStatus status,
            Instant submittedAt,
            @Nullable Instant decidedAt,
            @Nullable String decidedBy,
            @Nullable String rejectReason,
            @Nullable String studioId,
            @Nullable Long version) {
        this.id = id;
        this.applicantId = applicantId;
        this.name = name;
        this.intro = intro;
        this.status = status;
        this.submittedAt = submittedAt;
        this.decidedAt = decidedAt;
        this.decidedBy = decidedBy;
        this.rejectReason = rejectReason;
        this.studioId = studioId;
        this.version = version;
    }

    String id() {
        return id;
    }

    String applicantId() {
        return applicantId;
    }

    String name() {
        return name;
    }

    String intro() {
        return intro;
    }

    ApplicationStatus status() {
        return status;
    }

    Instant submittedAt() {
        return submittedAt;
    }

    @Nullable
    Instant decidedAt() {
        return decidedAt;
    }

    @Nullable
    String decidedBy() {
        return decidedBy;
    }

    @Nullable
    String rejectReason() {
        return rejectReason;
    }

    @Nullable
    String studioId() {
        return studioId;
    }

    @Nullable
    Long version() {
        return version;
    }
}
