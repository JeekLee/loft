package com.jeeklee.loft.track.domain.model.track;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** Per-user SoundCloud metadata. Only successful refreshes advance refreshRevision. */
@CheckReturnValue
public record SoundCloudTrack(
        @NonNull TrackId id,
        @NonNull MemberId owner,
        @NonNull String soundCloudId,
        @NonNull String url,
        @NonNull String title,
        @Nullable String artist,
        long durationMs,
        @Nullable String artworkUrl,
        boolean playable,
        long refreshRevision,
        @NonNull Instant createdAt)
        implements Track {
    public SoundCloudTrack {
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
