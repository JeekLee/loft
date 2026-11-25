package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import java.util.Set;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * The full set of people {@code listener} can hear now (Ruling R2): sent only when it changed, or fresh after the
 * listener joined, reconnected, rode the elevator or asked for a snapshot. It is the whole set, not a diff, so a
 * lost one is repaired by the next. {@code version} grows with every audible set the actor sends (world-wide), so
 * it is monotonic per listener even across a leave and re-join; a consumer keeps only the highest it has seen.
 *
 * @param listener whose set this is
 * @param connection the listener's current connection (Ruling R19: nobody in the disconnect grace is sent a set)
 * @param audible who the listener hears, never the listener
 * @param allowed who may subscribe to the listener's own tracks; outside a stage this equals audible
 * @param sameRoom the members of {@code audible} in the listener's room (heard at full gain); empty in the open
 * @param version monotonic, >= 1
 * @param floor the listener's floor when the set was computed (for a studio room, as in {@link FloorBroadcast}, the
 *     floor of its door); the wire scope, so a set computed before an elevator ride is dropped by the client after it
 * @param room the listener's studio room (M4), or null in the open; then the wire scope is the room's
 */
public record AudibleSet(
        @NonNull ParticipantId listener,
        @NonNull ConnectionId connection,
        @NonNull Set<ParticipantId> audible,
        @NonNull Set<ParticipantId> allowed,
        @NonNull Set<ParticipantId> sameRoom,
        long version,
        @NonNull FloorId floor,
        @Nullable RoomId room) {

    /** Symmetric hearing outside a performance. */
    public AudibleSet(
            ParticipantId listener,
            ConnectionId connection,
            Set<ParticipantId> audible,
            Set<ParticipantId> sameRoom,
            long version,
            FloorId floor,
            @Nullable RoomId room) {
        this(listener, connection, audible, audible, sameRoom, version, floor, room);
    }

    public AudibleSet {
        audible = Set.copyOf(audible);
        allowed = Set.copyOf(allowed);
        sameRoom = Set.copyOf(sameRoom);
        if (version < 1) {
            throw new IllegalArgumentException("Audible set version starts at 1");
        }
        if (!audible.containsAll(sameRoom)) {
            throw new IllegalArgumentException("sameRoom must be part of audible");
        }
    }
}
