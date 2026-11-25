package com.jeeklee.loft.playback.infrastructure.scheduler;

import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * {@link PlaybackScheduler} on one timer thread ({@code playback-timer}) that only hands due tasks to virtual
 * threads: a task takes a channel lock and touches the database, and must not hold up other channels' ends.
 * The delay is measured on the injected {@link Clock}; a wall clock stepped back makes a task fire early, which
 * the engine tolerates (it re-arms, and its sweep runs every second via {@link #every}).
 */
@Component
@RequiredArgsConstructor
class ExecutorPlaybackScheduler implements PlaybackScheduler, DisposableBean {

    private static final System.Logger LOG = System.getLogger(ExecutorPlaybackScheduler.class.getName());

    private final Clock clock;
    private final ScheduledThreadPoolExecutor scheduledThreadPoolExecutor = newTimer();
    private final ExecutorService executorService = Executors.newThreadPerTaskExecutor(
            Thread.ofVirtual().name("playback-due-", 0).factory());

    @Override
    public Scheduled every(Duration period, Runnable task) {
        AtomicBoolean running = new AtomicBoolean();
        Runnable once = () -> {
            // A slow run (a database blip) does not stack up further runs.
            if (running.compareAndSet(false, true)) {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    LOG.log(System.Logger.Level.WARNING, "Periodic playback task failed", e);
                } finally {
                    running.set(false);
                }
            }
        };
        ScheduledFuture<?> future = scheduledThreadPoolExecutor.scheduleAtFixedRate(
                () -> executorService.execute(once), period.toMillis(), period.toMillis(), TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public Scheduled schedule(Instant at, Runnable task) {
        long delayMs = Math.max(0, at.toEpochMilli() - clock.millis());
        ScheduledFuture<?> future = scheduledThreadPoolExecutor.schedule(
                () -> executorService.execute(task), delayMs, TimeUnit.MILLISECONDS);
        return () -> future.cancel(false);
    }

    @Override
    public void destroy() {
        scheduledThreadPoolExecutor.shutdownNow();
        executorService.shutdownNow();
    }

    private static ScheduledThreadPoolExecutor newTimer() {
        var timer = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "playback-timer");
            thread.setDaemon(true);
            return thread;
        });
        timer.setRemoveOnCancelPolicy(true);
        return timer;
    }
}
