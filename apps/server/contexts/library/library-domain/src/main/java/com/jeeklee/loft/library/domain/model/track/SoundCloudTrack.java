package com.jeeklee.loft.library.domain.model.track;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Per-user SoundCloud metadata. Only successful refreshes advance refreshRevision. */
@CheckReturnValue
public record SoundCloudTrack(
        TrackId id,
        MemberId owner,
        String soundCloudId,
        String url,
        String title,
        @Nullable String artist,
        long durationMs,
        @Nullable String artworkUrl,
        boolean playable,
        long refreshRevision,
        Instant createdAt)
        implements Track {
    public SoundCloudTrack {
        Objects.requireNonNull(id);
        Objects.requireNonNull(owner);
        Objects.requireNonNull(soundCloudId);
        Objects.requireNonNull(url);
        Objects.requireNonNull(title);
        Objects.requireNonNull(createdAt);
        if (refreshRevision < 0) throw new IllegalArgumentException("refreshRevision must be nonnegative");
    }

    public SoundCloudTrack refresh(SoundCloudTrack incoming) {
        return new SoundCloudTrack(
                id,
                owner,
                soundCloudId,
                incoming.url,
                incoming.title,
                incoming.artist,
                incoming.durationMs,
                incoming.artworkUrl,
                true,
                Math.incrementExact(refreshRevision),
                createdAt);
    }

    public SoundCloudTrack unplayable() {
        return new SoundCloudTrack(
                id, owner, soundCloudId, url, title, artist, durationMs, artworkUrl, false, refreshRevision, createdAt);
    }
}
