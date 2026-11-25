package com.jeeklee.loft.track.domain.model.library;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.track.domain.model.common.MemberId;
import com.jeeklee.loft.track.domain.model.track.TrackId;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lombok.NonNull;

/** A saved track, referring to the Track aggregate by id only. */
@CheckReturnValue
public record LibraryTrack(
        @NonNull LibraryTrackId id,
        @NonNull MemberId owner,
        @NonNull TrackId track,
        @NonNull Instant addedAt,
        @NonNull Map<UUID, Instant> memberships) {
    public LibraryTrack {
        memberships = Map.copyOf(memberships);
    }

    public LibraryTrack withMemberships(Map<UUID, Instant> next) {
        return new LibraryTrack(id, owner, track, addedAt, next);
    }
}
