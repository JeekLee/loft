package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.application.port.AudienceDirectory;
import lombok.NonNull;

/**
 * A place where music can play (M5 P6): a studio room, or the hall (floor 1 outside every studio). Floors 2 and up
 * outside the studios are no audience space.
 */
public sealed interface AudienceSpace {

    /** The one hall; its floor id is {@link AudienceDirectory#hallFloor()}. */
    AudienceSpace HALL = new Hall();

    /** The people inside studio {@code room} (disconnect grace included). */
    record Room(@NonNull RoomId room) implements AudienceSpace {}

    /** The people on the hall floor (floor 1) outside every studio (disconnect grace included). */
    record Hall() implements AudienceSpace {}
}
