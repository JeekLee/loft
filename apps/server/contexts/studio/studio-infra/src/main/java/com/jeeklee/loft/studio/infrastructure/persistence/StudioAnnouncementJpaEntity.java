package com.jeeklee.loft.studio.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "studio_announcement")
class StudioAnnouncementJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "studio_id", nullable = false, length = 36)
    private String studioId;

    @Column(name = "title", nullable = false, length = 40)
    private String title;

    @Column(name = "body", nullable = false, length = 300)
    private String body;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = true)
    private @Nullable Instant endsAt;

    @Column(name = "pinned", nullable = false)
    private boolean pinned;

    @Column(name = "taken_down_at", nullable = true)
    private @Nullable Instant takenDownAt;

    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @SuppressWarnings("NullAway.Init")
    protected StudioAnnouncementJpaEntity() {}

    StudioAnnouncementJpaEntity(
            UUID id,
            String studioId,
            String title,
            String body,
            Instant startsAt,
            @Nullable Instant endsAt,
            boolean pinned,
            @Nullable Instant takenDownAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.studioId = studioId;
        this.title = title;
        this.body = body;
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.pinned = pinned;
        this.takenDownAt = takenDownAt;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    UUID id() {
        return id;
    }

    String studioId() {
        return studioId;
    }

    String title() {
        return title;
    }

    String body() {
        return body;
    }

    Instant startsAt() {
        return startsAt;
    }

    @Nullable
    Instant endsAt() {
        return endsAt;
    }

    boolean pinned() {
        return pinned;
    }

    @Nullable
    Instant takenDownAt() {
        return takenDownAt;
    }

    long version() {
        return version;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant updatedAt() {
        return updatedAt;
    }
}
