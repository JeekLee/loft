package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "library_tracks")
public class LibraryTrackJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, length = 36)
    private String ownerId;

    @Column(name = "track_id", nullable = false)
    private UUID trackId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init")
    protected LibraryTrackJpaEntity() {}

    public LibraryTrackJpaEntity(UUID id, String ownerId, UUID trackId, Instant createdAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.trackId = trackId;
        this.createdAt = createdAt;
    }

    public UUID id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public UUID trackId() {
        return trackId;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
