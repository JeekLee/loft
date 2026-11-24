package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.AudienceSpace;

/**
 * Tells when an {@link AudienceSpace} empties or fills (M5 P6: playback stops a room's song when the last person
 * leaves and starts the next one when someone comes in). Listeners are called on a world-owned executor, one change
 * at a time in the order the actor made them, never on the actor thread; a listener may block briefly (database),
 * which only delays later notifications. A listener that throws is logged and skipped.
 */
@FunctionalInterface
public interface OccupancyFeed {

    /** Adds {@code listener} for every later change (no replay: subscribe before anyone can join). */
    void subscribe(OccupancyListener listener);

    /** One space emptied ({@code occupied = false}) or filled ({@code true}). */
    @FunctionalInterface
    interface OccupancyListener {
        void occupancyChanged(AudienceSpace space, boolean occupied);
    }
}
