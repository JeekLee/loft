package com.jeeklee.loft.library.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "soundcloud_tracks")
@DiscriminatorValue("SOUNDCLOUD")
class SoundCloudTrackJpaEntity extends TrackJpaEntity {
    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID soundCloudOwnerId;

    @Column(name = "soundcloud_id", nullable = false, length = 100, updatable = false)
    private String soundCloudId;

    @Column(nullable = false, columnDefinition = "text")
    private String url;

    @Column(name = "artwork_url", columnDefinition = "text")
    private @Nullable String artworkUrl;

    @Column(nullable = false)
    private boolean playable;

    @Column(name = "refresh_revision", nullable = false)
    private long refreshRevision;

    @SuppressWarnings("NullAway.Init")
    protected SoundCloudTrackJpaEntity() {}

    SoundCloudTrackJpaEntity(
            UUID id,
            UUID ownerId,
            String soundCloudId,
            String url,
            String title,
            @Nullable String artist,
            long durationMs,
            @Nullable String artworkUrl,
            boolean playable,
            long refreshRevision,
            Instant createdAt) {
        super(id, ownerId, title, artist, durationMs, createdAt);
        this.soundCloudOwnerId = ownerId;
        this.soundCloudId = soundCloudId;
        this.url = url;
        this.artworkUrl = artworkUrl;
        this.playable = playable;
        this.refreshRevision = refreshRevision;
    }

    void apply(SoundCloudTrackJpaEntity changed) {
        applyCommon(changed);
        url = changed.url;
        artworkUrl = changed.artworkUrl;
        playable = changed.playable;
        refreshRevision = changed.refreshRevision;
    }

    String soundCloudId() {
        return soundCloudId;
    }

    String url() {
        return url;
    }

    @Nullable
    String artworkUrl() {
        return artworkUrl;
    }

    boolean playable() {
        return playable;
    }

    long refreshRevision() {
        return refreshRevision;
    }
}
