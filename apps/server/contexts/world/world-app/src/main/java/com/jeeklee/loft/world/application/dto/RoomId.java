package com.jeeklee.loft.world.application.dto;

import lombok.NonNull;

/**
 * A room people can be inside: a studio, by its id as a string (planner contract, M3/M4). Two people in the same
 * room hear each other at any distance; someone inside and someone outside never do.
 */
public record RoomId(@NonNull String studioId) {

    public RoomId {
        if (studioId.isBlank()) {
            throw new IllegalArgumentException("RoomId needs a studio id");
        }
    }
}
