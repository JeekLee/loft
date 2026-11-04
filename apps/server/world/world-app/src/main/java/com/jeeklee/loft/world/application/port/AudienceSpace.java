package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.FloorId;

/**
 * A place where music can play (M5 P6): a studio room, or the hall (floor 1 outside every studio). Floors 2 and up
 * outside the studios are no audience space.
 */
public sealed interface AudienceSpace {

    /** The people inside studio {@code room} (disconnect grace included). */
    record Room(RoomId room) implements AudienceSpace {}

    /** The people on the hall floor {@code floor} (floor 1) outside every studio (disconnect grace included). */
    record Hall(FloorId floor) implements AudienceSpace {}
}
