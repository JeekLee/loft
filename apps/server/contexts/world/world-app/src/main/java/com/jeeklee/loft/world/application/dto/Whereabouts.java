package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * Where someone in the world is right now, as the actor answers a {@code WorldCommand.Locate} (M3 V5: the context of
 * a report). Someone in the disconnect grace is still where they were.
 *
 * @param floor their floor; in a studio room (M4), the floor of its door
 * @param room their studio room, or null in the open
 * @param position their feet, in the coordinates of the floor or room
 * @param connected whether the member has a connection (false during disconnect grace)
 * @param away the explicit away presence flag
 * @param performing where they perform on a live stage of an allocated studio (M22 R20a), else null
 */
public record Whereabouts(
        @NonNull FloorId floor,
        @Nullable RoomId room,
        @NonNull WorldPoint position,
        boolean connected,
        boolean away,
        @Nullable Performing performing) {

    public Whereabouts(FloorId floor, @Nullable RoomId room, WorldPoint position, boolean connected, boolean away) {
        this(floor, room, position, connected, away, null);
    }

    /** The floor number and door slot of the allocated studio whose stage they hold. */
    public record Performing(int floor, int slot) {}
}
