package com.jeeklee.loft.world.domain.event;

import com.jeeklee.loft.world.domain.exception.WorldErrorCode;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorSnapshot;
import com.jeeklee.loft.world.domain.model.FloorSummary;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.util.List;

/** A direct reply to one connection (wire seq 0). */
public sealed interface WorldReply {

    /** State of the receiver's floor (answer to join, resume and snapshot requests). */
    record Snapshot(FloorSnapshot snapshot) implements WorldReply {}

    /** The receiver rode the elevator; {@code snapshot} is the new floor. */
    record FloorChanged(FloorId from, FloorId to, FloorSnapshot snapshot) implements WorldReply {}

    /** The elevator's floor list in floor-number order. */
    record FloorList(List<FloorSummary> floors) implements WorldReply {
        public FloorList {
            floors = List.copyOf(floors);
        }
    }

    /**
     * A move was rejected: the authoritative position. {@code lastInputSeq} is the rejected Move's input seq so
     * the client can drop its predictions up to it.
     */
    record PositionCorrection(WorldPoint position, Facing facing, long lastInputSeq) implements WorldReply {}

    /** A command was refused; nothing changed. */
    record Rejected(WorldErrorCode code) implements WorldReply {}
}
