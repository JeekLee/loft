package com.jeeklee.loft.moderation.infrastructure.persistence;

import com.jeeklee.loft.moderation.domain.model.ReportReason;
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

/** Row of {@code loft.reports} (Flyway V900, renumbered at merge). Converted by {@link ReportEntityMapper}. */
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
            Instant createdAt) {
        this.id = id;
        this.reporterId = reporterId;
        this.targetId = targetId;
        this.reason = reason;
        this.detail = detail;
        this.context = context;
        this.createdAt = createdAt;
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
