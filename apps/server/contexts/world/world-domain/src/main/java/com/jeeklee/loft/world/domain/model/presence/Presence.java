package com.jeeklee.loft.world.domain.model.presence;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * One person in the world as others on the same floor see them. Immutable; the world actor replaces it on every
 * change. The floor is not part of it: the actor's floor membership is the only source (the wire carries it as
 * the scope). {@code seatId} is the map {@code seat} the person sits on, {@code null} while standing.
 */
@CheckReturnValue
public record Presence(
        @NonNull ParticipantId userId,
        @NonNull Profile profile,
        @NonNull WorldPoint position,
        @NonNull Facing facing,
        boolean moving,
        @Nullable String seatId,
        boolean away) {

    public Presence(
            ParticipantId userId,
            Profile profile,
            WorldPoint position,
            Facing facing,
            boolean moving,
            @Nullable String seatId) {
        this(userId, profile, position, facing, moving, seatId, false);
    }

    public Presence withAway(boolean value) {
        return new Presence(userId, profile, position, facing, moving, seatId, value);
    }

    public boolean seated() {
        return seatId != null;
    }

    public Presence withProfile(Profile newProfile) {
        return new Presence(userId, newProfile, position, facing, moving, seatId, away);
    }

    public Presence movedTo(WorldPoint newPosition, Facing newFacing, boolean nowMoving) {
        return new Presence(userId, profile, newPosition, newFacing, nowMoving, seatId, away);
    }

    public Presence stopped() {
        return new Presence(userId, profile, position, facing, false, seatId, away);
    }

    public Presence seatedOn(Seat seat) {
        return new Presence(userId, profile, seat.point(), seat.facing(), false, seat.id(), away);
    }

    public Presence standing() {
        return new Presence(userId, profile, position, facing, moving, null, away);
    }

    /** Arrives at {@code spawn} (of another floor), standing still and facing down. */
    public Presence arrivedAt(WorldPoint spawn) {
        return new Presence(userId, profile, spawn, Facing.DOWN, false, null, away);
    }
}
