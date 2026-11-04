package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The full set of people {@code listener} can hear now (Ruling R2): sent only when it changed, or fresh after the
 * listener joined, reconnected, rode the elevator or asked for a snapshot. It is the whole set, not a diff, so a
 * lost one is repaired by the next. {@code version} grows with every audible set the actor sends (world-wide), so
 * it is monotonic per listener even across a leave and re-join; a consumer keeps only the highest it has seen.
 *
 * @param listener whose set this is
 * @param connection the listener's current connection (nullable in the type, but since Ruling R19 nobody in the
 *     disconnect grace is sent a set)
 * @param audible who the listener hears, never the listener
 * @param sameRoom the members of {@code audible} in the listener's room (heard at full gain); empty in the open
 * @param version monotonic, >= 1
 */
public record AudibleSet(
        ParticipantId listener,
        @Nullable ConnectionId connection,
        Set<ParticipantId> audible,
        Set<ParticipantId> sameRoom,
        long version) {

    public AudibleSet {
        audible = Set.copyOf(audible);
        sameRoom = Set.copyOf(sameRoom);
        if (version < 1) {
            throw new IllegalArgumentException("Audible set version starts at 1");
        }
        if (!audible.containsAll(sameRoom)) {
            throw new IllegalArgumentException("sameRoom must be part of audible");
        }
    }
}
