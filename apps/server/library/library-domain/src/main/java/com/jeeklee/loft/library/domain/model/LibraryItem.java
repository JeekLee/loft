package com.jeeklee.loft.library.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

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
        Map<UUID, Instant> memberships) {
    public enum Source {
        UPLOAD,
        SOUNDCLOUD
    }

    public LibraryItem {
        memberships = Map.copyOf(memberships);
    }

    public LibraryItem withMemberships(Map<UUID, Instant> next) {
        return new LibraryItem(
                id, source, uploadId, trackId, url, title, artist, durationMs, artworkUrl, playable, addedAt, next);
    }

    public LibraryItem unplayable() {
        return new LibraryItem(
                id, source, uploadId, trackId, url, title, artist, durationMs, artworkUrl, false, addedAt, memberships);
    }
}
