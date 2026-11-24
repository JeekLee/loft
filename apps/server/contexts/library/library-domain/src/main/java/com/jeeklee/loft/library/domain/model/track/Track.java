package com.jeeklee.loft.library.domain.model.track;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** A user's uploaded or SoundCloud track; library membership has its own identity. */
public sealed interface Track permits UploadTrack, SoundCloudTrack {
    TrackId id();

    MemberId owner();

    String title();

    @Nullable
    String artist();

    long durationMs();

    @Nullable
    String artworkUrl();

    Instant createdAt();
}
