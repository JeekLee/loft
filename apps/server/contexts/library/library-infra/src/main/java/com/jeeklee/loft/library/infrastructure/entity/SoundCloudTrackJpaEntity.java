package com.jeeklee.loft.library.infrastructure.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "soundcloud_tracks")
@DiscriminatorValue("SOUNDCLOUD")
public class SoundCloudTrackJpaEntity extends TrackJpaEntity {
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

    public SoundCloudTrackJpaEntity(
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

    public void apply(SoundCloudTrackJpaEntity changed) {
        applyCommon(changed);
        url = changed.url;
        artworkUrl = changed.artworkUrl;
        playable = changed.playable;
        refreshRevision = changed.refreshRevision;
    }

    public String soundCloudId() {
        return soundCloudId;
    }

    public String url() {
        return url;
    }

    @Nullable
    public String artworkUrl() {
        return artworkUrl;
    }

    public boolean playable() {
        return playable;
    }

    public long refreshRevision() {
        return refreshRevision;
    }
}
