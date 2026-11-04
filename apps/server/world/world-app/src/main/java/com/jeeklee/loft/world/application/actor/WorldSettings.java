package com.jeeklee.loft.world.application.actor;

import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.service.MovementRules;
import java.time.Duration;

/**
 * Tunables of the world actor.
 *
 * @param worldId the world's id on the wire (one world, "loft", R2)
 * @param entryFloor the floor a join lands on
 * @param capacity people in the building at once, presences in their grace period included
 * @param tickPeriod position batching period (50 ms = 20 Hz)
 * @param grace how long a disconnected presence stays
 * @param checkPeriod how often the periodic check runs (bounds how late a grace expiry is seen)
 * @param chatPerSecond speech bubbles per user per second (sliding window)
 * @param emotesPerSecond emotes per user per second (sliding window)
 * @param sitsPerSecond sit and stand commands per user per second together (sliding window)
 * @param elevatorRidesPerSecond elevator rides per user per second (sliding window)
 * @param seatReachPx how close the feet must be to a seat to sit (1.5 tiles)
 * @param elevatorMarginPx how far outside an elevator area the feet may be (1 tile)
 */
public record WorldSettings(
        String worldId,
        FloorId entryFloor,
        int capacity,
        Duration tickPeriod,
        Duration grace,
        Duration checkPeriod,
        MovementRules movement,
        int chatPerSecond,
        int emotesPerSecond,
        int sitsPerSecond,
        int elevatorRidesPerSecond,
        double seatReachPx,
        int elevatorMarginPx) {

    public static WorldSettings defaults() {
        int tile = MovementRules.TILE_SIZE_PX;
        return new WorldSettings(
                "loft",
                new FloorId("1"),
                50,
                Duration.ofMillis(50),
                Duration.ofSeconds(10),
                Duration.ofSeconds(1),
                MovementRules.defaults(),
                2,
                3,
                2,
                1,
                1.5 * tile,
                tile);
    }
}
