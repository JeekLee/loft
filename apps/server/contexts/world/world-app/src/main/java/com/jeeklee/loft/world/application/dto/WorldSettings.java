package com.jeeklee.loft.world.application.dto;

import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.hearing.HearingRange;
import com.jeeklee.loft.world.domain.service.MovementRules;
import java.time.Duration;
import lombok.NonNull;

/**
 * Tunables of the world actor.
 *
 * @param worldId the world's id on the wire (one world, "loft", R2)
 * @param entryFloor the floor a join lands on
 * @param capacity people in the building at once, presences in their grace period included
 * @param tickPeriod position batching period (50 ms = 20 Hz)
 * @param grace how long an unexpected disconnect stays away
 * @param leaveGrace how long an intentional exit can silently resume (10 s)
 * @param checkPeriod how often the periodic check runs (bounds how late a grace expiry is seen)
 * @param chatPerSecond speech bubbles per user per second (sliding window)
 * @param emotesPerSecond emotes per user per second (sliding window)
 * @param sitsPerSecond sit and stand commands per user per second together (sliding window)
 * @param elevatorRidesPerSecond elevator rides per user per second (sliding window)
 * @param seatReachPx how close the feet must be to a seat to sit (1.5 tiles)
 * @param elevatorMarginPx how far outside an elevator area the feet may be (1 tile)
 * @param hearing voice range in the open (Ruling R1: enter 5 tiles, leave 6 tiles)
 * @param audibleEveryTicks audible sets are recomputed every this many ticks (4 = 5 Hz at 20 Hz, Ruling R2)
 */
public record WorldSettings(
        @NonNull String worldId,
        @NonNull FloorId entryFloor,
        int capacity,
        @NonNull Duration tickPeriod,
        @NonNull Duration grace,
        @NonNull Duration checkPeriod,
        @NonNull MovementRules movement,
        int chatPerSecond,
        int emotesPerSecond,
        int sitsPerSecond,
        int elevatorRidesPerSecond,
        double seatReachPx,
        int elevatorMarginPx,
        @NonNull HearingRange hearing,
        int audibleEveryTicks,
        @NonNull Duration leaveGrace) {

    public WorldSettings {
        if (audibleEveryTicks < 1) {
            throw new IllegalArgumentException("audibleEveryTicks must be >= 1");
        }
    }

    /** Settings with the production intentional-exit grace. */
    public WorldSettings(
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
            int elevatorMarginPx,
            HearingRange hearing,
            int audibleEveryTicks) {
        this(
                worldId,
                entryFloor,
                capacity,
                tickPeriod,
                grace,
                checkPeriod,
                movement,
                chatPerSecond,
                emotesPerSecond,
                sitsPerSecond,
                elevatorRidesPerSecond,
                seatReachPx,
                elevatorMarginPx,
                hearing,
                audibleEveryTicks,
                Duration.ofSeconds(10));
    }

    /** Settings with the default hearing range and cadence. */
    public WorldSettings(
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
        this(
                worldId,
                entryFloor,
                capacity,
                tickPeriod,
                grace,
                checkPeriod,
                movement,
                chatPerSecond,
                emotesPerSecond,
                sitsPerSecond,
                elevatorRidesPerSecond,
                seatReachPx,
                elevatorMarginPx,
                HearingRange.defaults(),
                DEFAULT_AUDIBLE_EVERY_TICKS);
    }

    public static final int DEFAULT_AUDIBLE_EVERY_TICKS = 4;

    public static WorldSettings defaults() {
        int tile = MovementRules.TILE_SIZE_PX;
        return new WorldSettings(
                "loft",
                new FloorId("1"),
                50,
                Duration.ofMillis(50),
                Duration.ofMinutes(10),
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
