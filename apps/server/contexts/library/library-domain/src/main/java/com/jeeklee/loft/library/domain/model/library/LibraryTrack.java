package com.jeeklee.loft.library.domain.model.library;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.track.TrackId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** A saved track, referring to the Track aggregate by id only. */
@CheckReturnValue
public record LibraryTrack(
        LibraryTrackId id, MemberId owner, TrackId track, Instant addedAt, Map<UUID, Instant> memberships) {
    public LibraryTrack {
        memberships = Map.copyOf(memberships);
    }

    public LibraryTrack withMemberships(Map<UUID, Instant> next) {
        return new LibraryTrack(id, owner, track, addedAt, next);
    }
}
