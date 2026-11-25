package com.jeeklee.loft.world.domain.event;

import com.jeeklee.loft.shared.exception.ErrorCode;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.floor.FloorSummary;
import com.jeeklee.loft.world.domain.model.studio.StudioExitReason;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.util.List;
import lombok.NonNull;

/** A direct reply to one connection (wire seq 0). */
public sealed interface WorldReply {

    /** State of the receiver's floor (answer to join, resume and snapshot requests). */
    record Snapshot(@NonNull FloorSnapshot snapshot) implements WorldReply {}

    /** The receiver rode the elevator; {@code snapshot} is the new floor. */
    record FloorChanged(
            @NonNull FloorId from,
            @NonNull FloorId to,
            @NonNull FloorSnapshot snapshot) implements WorldReply {}

    /** Floors in number order and the public studios on floor 1 in slot order (direct ListFloors reply). */
    record FloorList(
            @NonNull List<FloorSummary> floors, @NonNull List<StudioSlot> publicStudios) implements WorldReply {
        public FloorList {
            floors = List.copyOf(floors);
            publicStudios = List.copyOf(publicStudios);
        }
    }

    /**
     * A move was rejected: the authoritative position. {@code lastInputSeq} is the rejected Move's input seq so
     * the client can drop its predictions up to it.
     */
    record StageMove(@NonNull WorldPoint position, @NonNull Facing facing) implements WorldReply {}

    record PositionCorrection(
            @NonNull WorldPoint position, @NonNull Facing facing, long lastInputSeq) implements WorldReply {}

    /** A command was refused; nothing changed. {@code code} is a {@code WLD-} or (studio entry) {@code STU-} code. */
    record Rejected(@NonNull ErrorCode code, int retryAfterMinutes) implements WorldReply {
        public Rejected(ErrorCode code) {
            this(code, 0);
        }
    }

    /** The receiver entered a studio; {@code snapshot} is the room (its seq baseline). */
    record StudioEntered(
            @NonNull StudioInfo studio, @NonNull FloorSnapshot snapshot) implements WorldReply {}

    /** Same room and scope, with its new map and all members already placed (M18). */
    record StudioRedesigned(@NonNull FloorSnapshot snapshot) implements WorldReply {}

    /** The receiver came out of studio {@code studioId}; {@code snapshot} is the floor it now stands on. */
    record StudioExited(
            @NonNull String studioId,
            @NonNull StudioExitReason reason,
            @NonNull FloorSnapshot snapshot,
            long banUntilMs)
            implements WorldReply {
        public StudioExited(String studioId, StudioExitReason reason, FloorSnapshot snapshot) {
            this(studioId, reason, snapshot, 0);
        }
    }

    record KickResult(@NonNull String userId) implements WorldReply {}

    /** World hint: the elevator's floor list changed; a client with it open asks again (at most once a second). */
    record FloorsChanged() implements WorldReply {}
}
