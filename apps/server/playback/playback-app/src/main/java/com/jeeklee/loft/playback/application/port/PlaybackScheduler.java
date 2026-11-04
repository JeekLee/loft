package com.jeeklee.loft.playback.application.port;

import java.time.Duration;
import java.time.Instant;

/**
 * Runs tasks at server times (the end of the playing item) and periodically (the engine's sweep). The infra
 * implementation uses a timer thread and hands the tasks to its own executor; tests use a virtual clock. A one-shot
 * task runs at most once and may run early (a wall clock stepped back) or never (shutdown): the engine re-arms after
 * every due and sweeps, so it does not rely on either. {@link Scheduled#cancel()} after a run is a no-op.
 */
public interface PlaybackScheduler {

    Scheduled schedule(Instant at, Runnable task);

    /** Runs {@code task} every {@code period}, first after one period, until cancelled. */
    Scheduled every(Duration period, Runnable task);

    /** A scheduled task. */
    interface Scheduled {
        void cancel();
    }
}
