package com.jeeklee.loft.world.application.port;

import java.time.Duration;

/**
 * Fires periodic actions for the world actor (the 20 Hz tick, the periodic check). The action only enqueues a
 * command on the actor. Tests use a virtual scheduler driven by a virtual clock.
 */
public interface WorldScheduler {

    /** Runs {@code action} every {@code period}, first after one period. */
    Cancellable scheduleAtFixedRate(Duration period, Runnable action);

    /** Handle to stop a scheduled action. */
    @FunctionalInterface
    interface Cancellable {
        void cancel();
    }
}
