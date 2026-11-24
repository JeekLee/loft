package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Common state of the joined Track hierarchy. */
@Entity
@Table(name = "tracks")
@Inheritance(strategy = InheritanceType.JOINED)
@DiscriminatorColumn(name = "kind", length = 16)
public abstract class TrackJpaEntity {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(nullable = false, columnDefinition = "text")
    private String title;

    @Column(columnDefinition = "text")
    private @Nullable String artist;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected TrackJpaEntity() {}

    TrackJpaEntity(UUID id, UUID ownerId, String title, @Nullable String artist, long durationMs, Instant createdAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.artist = artist;
        this.durationMs = durationMs;
        this.createdAt = createdAt;
    }

    void applyTitle(TrackJpaEntity changed) {
        title = changed.title;
    }

    void applyCommon(TrackJpaEntity changed) {
        title = changed.title;
        artist = changed.artist;
        durationMs = changed.durationMs;
    }

    public UUID id() {
        return id;
    }

    public UUID ownerId() {
        return ownerId;
    }

    public String title() {
        return title;
    }

    @Nullable
    public String artist() {
        return artist;
    }

    public long durationMs() {
        return durationMs;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
