package com.jeeklee.loft.library.infrastructure.entity;

import com.jeeklee.loft.library.domain.model.track.CoverFormat;
import com.jeeklee.loft.library.infrastructure.mapper.TrackEntityMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Upload-specific state (Flyway V36). Converted by {@link TrackEntityMapper}. */
@Entity
@Table(name = "upload_tracks")
@jakarta.persistence.DiscriminatorValue("UPLOAD")
public class UploadTrackJpaEntity extends TrackJpaEntity {

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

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

    @SuppressWarnings("NullAway.Init") // JPA only
    protected UploadTrackJpaEntity() {}

    public UploadTrackJpaEntity(
            UUID id,
            UUID ownerId,
            String title,
            long durationMs,
            long sizeBytes,
            @Nullable CoverFormat coverFormat,
            long coverBytes,
            @Nullable String coverToken,
            @Nullable Integer encoderDelaySamples,
            @Nullable Integer encoderPaddingSamples,
            Instant createdAt) {
        super(id, ownerId, title, null, durationMs, createdAt);
        this.sizeBytes = sizeBytes;
        this.coverFormat = coverFormat;
        this.coverBytes = coverBytes;
        this.coverToken = coverToken;
        this.encoderDelaySamples = encoderDelaySamples;
        this.encoderPaddingSamples = encoderPaddingSamples;
    }

    /** Copies what may change (title, cover) from {@code changed}, a mapped copy of the same upload. */
    public void apply(UploadTrackJpaEntity changed) {
        applyTitle(changed);
        this.coverFormat = changed.coverFormat;
        this.coverBytes = changed.coverBytes;
        this.coverToken = changed.coverToken;
    }

    public long sizeBytes() {
        return sizeBytes;
    }

    @Nullable
    public CoverFormat coverFormat() {
        return coverFormat;
    }

    public long coverBytes() {
        return coverBytes;
    }

    @Nullable
    public String coverToken() {
        return coverToken;
    }

    @Nullable
    public Integer encoderDelaySamples() {
        return encoderDelaySamples;
    }

    @Nullable
    public Integer encoderPaddingSamples() {
        return encoderPaddingSamples;
    }
}
