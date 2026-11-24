package com.jeeklee.loft.playback.infrastructure.entity;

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
public class PlaybackItemJpaEntity {

    @Enumerated(EnumType.STRING)
    @Column(name = "lane", nullable = false, updatable = false, length = 16)
    private Lane lane = Lane.QUEUE;

    public Lane lane() {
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

    public PlaybackItemJpaEntity(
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

    public UUID id() {
        return id;
    }

    public String channelId() {
        return channelId;
    }

    public long position() {
        return position;
    }

    public void moveTo(long newPosition) {
        position = newPosition;
    }

    public ItemSource source() {
        return source;
    }

    public String sourceRef() {
        return sourceRef;
    }

    @Nullable
    public String sourceUrl() {
        return sourceUrl;
    }

    public String title() {
        return title;
    }

    public int durationMs() {
        return durationMs;
    }

    @Nullable
    public String thumbnailUrl() {
        return thumbnailUrl;
    }

    public UUID addedByUserId() {
        return addedByUserId;
    }

    public String addedByName() {
        return addedByName;
    }

    public boolean perform() {
        return perform;
    }

    public Instant createdAt() {
        return createdAt;
    }
}
