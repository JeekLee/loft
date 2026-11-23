package com.jeeklee.loft.playback.infrastructure.persistence;

import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.Lane;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.playback_item} (Flyway V8). Only the position changes after insert. */
@Entity
@Table(name = "playback_item")
class PlaybackItemJpaEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "lane", nullable = false, updatable = false, length = 16)
    private Lane lane = Lane.QUEUE;

    Lane lane() {
        return lane;
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "channel_id", nullable = false, updatable = false, length = 48)
    private String channelId;

    @Column(name = "position", nullable = false)
    private long position;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, updatable = false, length = 16)
    private ItemSource source;

    @Column(name = "source_ref", nullable = false, updatable = false, length = 64)
    private String sourceRef;

    @Column(name = "source_url", updatable = false, length = 512)
    private @Nullable String sourceUrl;

    @Column(name = "title", nullable = false, updatable = false, length = 200)
    private String title;

    @Column(name = "duration_ms", nullable = false, updatable = false)
    private int durationMs;

    @Column(name = "thumbnail_url", updatable = false, length = 512)
    private @Nullable String thumbnailUrl;

    @Column(name = "added_by_user_id", nullable = false, updatable = false)
    private UUID addedByUserId;

    @Column(name = "added_by_name", nullable = false, updatable = false, length = 64)
    private String addedByName;

    @Column(name = "perform", nullable = false, updatable = false)
    private boolean perform;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected PlaybackItemJpaEntity() {}

    PlaybackItemJpaEntity(
            UUID id,
            String channelId,
            long position,
            ItemSource source,
            String sourceRef,
            String title,
            int durationMs,
            @Nullable String thumbnailUrl,
            UUID addedByUserId,
            String addedByName,
            boolean perform,
            Instant createdAt,
            @Nullable String sourceUrl,
            Lane lane) {
        this.lane = lane;
        this.id = id;
        this.channelId = channelId;
        this.position = position;
        this.source = source;
        this.sourceRef = sourceRef;
        this.title = title;
        this.durationMs = durationMs;
        this.thumbnailUrl = thumbnailUrl;
        this.addedByUserId = addedByUserId;
        this.addedByName = addedByName;
        this.perform = perform;
        this.createdAt = createdAt;
        this.sourceUrl = sourceUrl;
    }

    UUID id() {
        return id;
    }

    String channelId() {
        return channelId;
    }

    long position() {
        return position;
    }

    void moveTo(long newPosition) {
        position = newPosition;
    }

    ItemSource source() {
        return source;
    }

    String sourceRef() {
        return sourceRef;
    }

    @Nullable
    String sourceUrl() {
        return sourceUrl;
    }

    String title() {
        return title;
    }

    int durationMs() {
        return durationMs;
    }

    @Nullable
    String thumbnailUrl() {
        return thumbnailUrl;
    }

    UUID addedByUserId() {
        return addedByUserId;
    }

    String addedByName() {
        return addedByName;
    }

    boolean perform() {
        return perform;
    }

    Instant createdAt() {
        return createdAt;
    }
}
