package com.jeeklee.loft.upload.infrastructure.persistence;

import com.jeeklee.loft.upload.domain.model.CoverFormat;
import com.jeeklee.loft.upload.domain.model.LyricsKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Row of {@code loft.uploads} (Flyway V901, renumbered at merge). Converted by {@link UploadEntityMapper}. */
@Entity
@Table(name = "uploads")
class UploadJpaEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "duration_ms", nullable = false, updatable = false)
    private long durationMs;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "lyrics", nullable = false, columnDefinition = "text")
    private String lyrics;

    @Enumerated(EnumType.STRING)
    @Column(name = "lyrics_kind", nullable = false, length = 8)
    private LyricsKind lyricsKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "cover_format", length = 8)
    private @Nullable CoverFormat coverFormat;

    @Column(name = "cover_bytes", nullable = false)
    private long coverBytes;

    @Column(name = "cover_token", length = 16)
    private @Nullable String coverToken;

    @Column(name = "encoder_delay_samples", updatable = false)
    private @Nullable Integer encoderDelaySamples;

    @Column(name = "encoder_padding_samples", updatable = false)
    private @Nullable Integer encoderPaddingSamples;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @SuppressWarnings("NullAway.Init") // JPA only
    protected UploadJpaEntity() {}

    UploadJpaEntity(
            UUID id,
            UUID ownerId,
            String title,
            long durationMs,
            long sizeBytes,
            String lyrics,
            LyricsKind lyricsKind,
            @Nullable CoverFormat coverFormat,
            long coverBytes,
            @Nullable String coverToken,
            @Nullable Integer encoderDelaySamples,
            @Nullable Integer encoderPaddingSamples,
            Instant createdAt) {
        this.id = id;
        this.ownerId = ownerId;
        this.title = title;
        this.durationMs = durationMs;
        this.sizeBytes = sizeBytes;
        this.lyrics = lyrics;
        this.lyricsKind = lyricsKind;
        this.coverFormat = coverFormat;
        this.coverBytes = coverBytes;
        this.coverToken = coverToken;
        this.encoderDelaySamples = encoderDelaySamples;
        this.encoderPaddingSamples = encoderPaddingSamples;
        this.createdAt = createdAt;
    }

    /** Copies what may change (title, lyrics, cover) from {@code changed}, a mapped copy of the same upload. */
    void apply(UploadJpaEntity changed) {
        this.title = changed.title;
        this.lyrics = changed.lyrics;
        this.lyricsKind = changed.lyricsKind;
        this.coverFormat = changed.coverFormat;
        this.coverBytes = changed.coverBytes;
        this.coverToken = changed.coverToken;
    }

    UUID id() {
        return id;
    }

    UUID ownerId() {
        return ownerId;
    }

    String title() {
        return title;
    }

    long durationMs() {
        return durationMs;
    }

    long sizeBytes() {
        return sizeBytes;
    }

    String lyrics() {
        return lyrics;
    }

    LyricsKind lyricsKind() {
        return lyricsKind;
    }

    @Nullable
    CoverFormat coverFormat() {
        return coverFormat;
    }

    long coverBytes() {
        return coverBytes;
    }

    @Nullable
    String coverToken() {
        return coverToken;
    }

    @Nullable
    Integer encoderDelaySamples() {
        return encoderDelaySamples;
    }

    @Nullable
    Integer encoderPaddingSamples() {
        return encoderPaddingSamples;
    }

    Instant createdAt() {
        return createdAt;
    }
}
