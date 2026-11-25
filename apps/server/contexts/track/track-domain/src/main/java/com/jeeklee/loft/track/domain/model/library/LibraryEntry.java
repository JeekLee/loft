package com.jeeklee.loft.track.domain.model.library;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.track.domain.model.track.*;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Immutable read snapshot joining two aggregates; LibraryTrack itself refers only to a TrackId. */
@CheckReturnValue
public record LibraryEntry(
        @NonNull LibraryTrack saved, @NonNull Track track) {
    public LibraryEntry {
        if (!saved.track().equals(track.id()) || !saved.owner().equals(track.owner()))
            throw new IllegalArgumentException("LibraryTrack and Track must have matching identity and owner");
    }

    public enum Source {
        UPLOAD,
        SOUNDCLOUD;

        public static Source of(String value) {
            try {
                return valueOf(value);
            } catch (IllegalArgumentException e) {
                throw com.jeeklee.loft.shared.exception.ExceptionCreator.create(
                        com.jeeklee.loft.shared.exception.CommonErrorCode.INVALID_REQUEST);
            }
        }
    }

    public UUID id() {
        return saved.id().uuid();
    }

    public Source source() {
        return track instanceof UploadTrack ? Source.UPLOAD : Source.SOUNDCLOUD;
    }

    public @Nullable UUID uploadId() {
        return track instanceof UploadTrack ? track.id().uuid() : null;
    }

    public @Nullable String trackId() {
        return track instanceof SoundCloudTrack sc ? sc.soundCloudId() : null;
    }

    public @Nullable String url() {
        return track instanceof SoundCloudTrack sc ? sc.url() : null;
    }

    public String title() {
        return track.title();
    }

    public @Nullable String artist() {
        return track.artist();
    }

    public int durationMs() {
        return Math.toIntExact(track.durationMs());
    }

    public @Nullable String artworkUrl() {
        return track.artworkUrl();
    }

    public boolean playable() {
        return !(track instanceof SoundCloudTrack sc) || sc.playable();
    }

    public long refreshRevision() {
        return track instanceof SoundCloudTrack sc ? sc.refreshRevision() : 0;
    }

    public Instant addedAt() {
        return saved.addedAt();
    }

    public Map<UUID, Instant> memberships() {
        return saved.memberships();
    }

    public LibraryEntry withMemberships(Map<UUID, Instant> next) {
        return new LibraryEntry(saved.withMemberships(next), track);
    }

    public LibraryEntry unplayable() {
        return track instanceof SoundCloudTrack sc ? new LibraryEntry(saved, sc.unplayable()) : this;
    }
}
