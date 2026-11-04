package com.jeeklee.loft.playback.infrastructure.scheduler;

import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * {@link PlaybackScheduler} on one timer thread ({@code playback-timer}) that only hands due tasks to virtual
 * threads: a task takes a channel lock and touches the database, and must not hold up other channels' ends.
 * The delay is measured on the injected {@link Clock}.
 */
@Component
class ExecutorPlaybackScheduler implements PlaybackScheduler, DisposableBean {

    private final Clock clock;
    private final ScheduledThreadPoolExecutor timer;
    private final ExecutorService workers = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("playback-due-", 0).factory());

    ExecutorPlaybackScheduler(Clock clock) {
        this.clock = clock;
        this.timer = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "playback-timer");
            thread.setDaemon(true);
            return thread;
        });
        timer.setRemoveOnCancelPolicy(true);
    }

    @Override
    public Scheduled schedule(Instant at, Runnable task) {
        long delayMs = Math.max(0, at.toEpochMilli() - clock.millis());
        ScheduledFuture<?> future =
                timer.schedule(() -> workers.execute(task), delayMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public void destroy() {
        timer.shutdownNow();
        workers.shutdownNow();
    }
}
