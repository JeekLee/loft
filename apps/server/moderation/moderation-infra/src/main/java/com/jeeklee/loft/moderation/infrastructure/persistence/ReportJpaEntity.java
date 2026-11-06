package com.jeeklee.loft.moderation.infrastructure.persistence;

import com.jeeklee.loft.moderation.domain.model.ReportReason;
import com.jeeklee.loft.moderation.domain.model.ReportStudioId;
import com.jeeklee.loft.moderation.domain.model.ReportSubject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.reports} (Flyway V7). Converted by {@link ReportEntityMapper}. */
@Entity
@Table(name = "reports")
class ReportJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "reporter_id", nullable = false, updatable = false)
    private UUID reporterId;

    @Column(name = "target_id", nullable = false, updatable = false)
    private UUID targetId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason", nullable = false, updatable = false, length = 16)
    private ReportReason reason;

    @Column(name = "detail", updatable = false, length = 500)
    private @Nullable String detail;

    /** {@code ReportContext} as JSON ({@link ReportEntityMapper}). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "context", nullable = false, updatable = false)
    private String context;

    @Enumerated(EnumType.STRING)
    @Column(name = "subject_kind", updatable = false, length = 16)
    private ReportSubject.@Nullable Kind subjectKind;

    @Column(name = "subject_studio_id", updatable = false, length = 36)
    private @Nullable String subjectStudioId;

    @Column(name = "subject_photo_version", updatable = false)
    private @Nullable Long subjectPhotoVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected ReportJpaEntity() {}

    ReportJpaEntity(
            UUID id,
            UUID reporterId,
            UUID targetId,
            ReportReason reason,
            @Nullable String detail,
            String context,
            Instant createdAt,
            ReportSubject subject) {
        this.subjectKind = subject.kind();
        this.subjectStudioId =
                subject.studioId() == null ? null : subject.studioId().value();
        this.subjectPhotoVersion = subject.photoVersion();
        this.id = id;
        this.reporterId = reporterId;
        this.targetId = targetId;
        this.reason = reason;
        this.detail = detail;
        this.context = context;
        this.createdAt = createdAt;
    }

    ReportSubject subject() {
        return subjectKind == null
                ? ReportSubject.member()
                : new ReportSubject(
                        subjectKind,
                        subjectStudioId == null ? null : new ReportStudioId(subjectStudioId),
                        subjectPhotoVersion);
    }

    UUID id() {
        return id;
    }

    UUID reporterId() {
        return reporterId;
    }

    UUID targetId() {
        return targetId;
    }

    ReportReason reason() {
        return reason;
    }

    @Nullable
    String detail() {
        return detail;
    }

    String context() {
        return context;
    }

    Instant createdAt() {
        return createdAt;
    }
}
