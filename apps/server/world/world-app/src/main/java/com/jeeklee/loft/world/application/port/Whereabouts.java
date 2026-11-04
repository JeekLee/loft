package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import org.jspecify.annotations.Nullable;

/**
 * Where someone in the world is right now, as the actor answers a {@code WorldCommand.Locate} (M3 V5: the context of
 * a report). Someone in the disconnect grace is still where they were.
 *
 * @param floor their floor; in a studio room (M4), the floor of its door
 * @param room their studio room, or null in the open
 * @param position their feet, in the coordinates of the floor or room
 */
public record Whereabouts(FloorId floor, @Nullable RoomId room, WorldPoint position) {}
