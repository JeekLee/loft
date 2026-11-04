package com.jeeklee.loft.studio.infrastructure.persistence;

import com.jeeklee.loft.studio.domain.model.NoticeKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.studio_notice}, converted by {@link StudioNoticeEntityMapper}. */
@Entity
@Table(name = "studio_notice")
class StudioNoticeJpaEntity {

    @Id
    @Column(name = "id", length = 36)
    private String id;

    @Column(name = "recipient_id", nullable = false, length = 36, updatable = false)
    private String recipientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16, updatable = false)
    private NoticeKind kind;

    @Column(name = "studio_name", nullable = false, length = 20, updatable = false)
    private String studioName;

    @Column(name = "reason", length = 200, updatable = false)
    private @Nullable String reason;

    @Column(name = "floor", updatable = false)
    private @Nullable Integer floor;

    @Column(name = "slot", updatable = false)
    private @Nullable Integer slot;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "acked_at")
    private @Nullable Instant ackedAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected StudioNoticeJpaEntity() {}

    @SuppressWarnings("TooManyParameters")
    StudioNoticeJpaEntity(
            String id,
            String recipientId,
            NoticeKind kind,
            String studioName,
            @Nullable String reason,
            @Nullable Integer floor,
            @Nullable Integer slot,
            Instant createdAt,
            @Nullable Instant ackedAt) {
        this.id = id;
        this.recipientId = recipientId;
        this.kind = kind;
        this.studioName = studioName;
        this.reason = reason;
        this.floor = floor;
        this.slot = slot;
        this.createdAt = createdAt;
        this.ackedAt = ackedAt;
    }

    String id() {
        return id;
    }

    String recipientId() {
        return recipientId;
    }

    NoticeKind kind() {
        return kind;
    }

    String studioName() {
        return studioName;
    }

    @Nullable
    String reason() {
        return reason;
    }

    @Nullable
    Integer floor() {
        return floor;
    }

    @Nullable
    Integer slot() {
        return slot;
    }

    Instant createdAt() {
        return createdAt;
    }

    @Nullable
    Instant ackedAt() {
        return ackedAt;
    }
}
