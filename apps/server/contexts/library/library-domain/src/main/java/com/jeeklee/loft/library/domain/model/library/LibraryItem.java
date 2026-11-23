package com.jeeklee.loft.library.domain.model.library;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** refreshRevision is internal: only successful metadata re-saves advance it, never membership edits. */
@CheckReturnValue
public record LibraryItem(
        UUID id,
        Source source,
        @Nullable UUID uploadId,
        @Nullable String trackId,
        @Nullable String url,
        String title,
        @Nullable String artist,
        int durationMs,
        @Nullable String artworkUrl,
        boolean playable,
        Instant addedAt,
        Map<UUID, Instant> memberships,
        long refreshRevision) {
    public enum Source {
        UPLOAD,
        SOUNDCLOUD
    }

    public LibraryItem {
        memberships = Map.copyOf(memberships);
    }

    /** New items start at revision zero; only a successful SoundCloud refresh advances it. */
    public LibraryItem(
            UUID id,
            Source source,
            @Nullable UUID uploadId,
            @Nullable String trackId,
            @Nullable String url,
            String title,
            @Nullable String artist,
            int durationMs,
            @Nullable String artworkUrl,
            boolean playable,
            Instant addedAt,
            Map<UUID, Instant> memberships) {
        this(
                id,
                source,
                uploadId,
                trackId,
                url,
                title,
                artist,
                durationMs,
                artworkUrl,
                playable,
                addedAt,
                memberships,
                0);
    }

    public LibraryItem withMemberships(Map<UUID, Instant> next) {
        return new LibraryItem(
                id,
                source,
                uploadId,
                trackId,
                url,
                title,
                artist,
                durationMs,
                artworkUrl,
                playable,
                addedAt,
                next,
                refreshRevision);
    }

    public LibraryItem unplayable() {
        return new LibraryItem(
                id,
                source,
                uploadId,
                trackId,
                url,
                title,
                artist,
                durationMs,
                artworkUrl,
                false,
                addedAt,
                memberships,
                refreshRevision);
    }
}
