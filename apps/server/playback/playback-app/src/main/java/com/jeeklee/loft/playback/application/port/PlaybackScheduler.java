package com.jeeklee.loft.playback.application.port;

import java.time.Instant;

/**
 * Runs a task at a server time (the end of the playing item). The infra implementation uses a timer thread and
 * hands the task to its own executor; tests use a virtual clock. A task runs at most once; {@link
 * Scheduled#cancel()} after it ran is a no-op.
 */
public interface PlaybackScheduler {

    Scheduled schedule(Instant at, Runnable task);

    /** A scheduled task. */
    interface Scheduled {
        void cancel();
    }
}
