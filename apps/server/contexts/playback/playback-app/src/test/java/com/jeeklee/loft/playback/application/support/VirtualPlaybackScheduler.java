package com.jeeklee.loft.playback.application.support;

import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A {@link PlaybackScheduler} on a virtual clock: nothing runs until the test advances time; then every task due
 * by the target runs in time order (on the test thread) with the clock set to its due time, including tasks the
 * running ones schedule. It can misbehave like a real timer: fire one-shots early ({@link #fireEarlyBy}) or lose
 * them ({@link #loseOneShots}).
 */
public final class VirtualPlaybackScheduler implements PlaybackScheduler {

    private final MutableClock clock;
    private final List<Task> tasks = new ArrayList<>();
    private long sequence;
    private long earlyMs;
    private boolean losing;
    public boolean rejecting;

    public VirtualPlaybackScheduler(MutableClock clock) {
        this.clock = clock;
    }

    /** One-shots scheduled from now on run {@code ms} before their time (a wall clock stepped back). */
    public synchronized void fireEarlyBy(long ms) {
        earlyMs = ms;
    }

    /** One-shots scheduled from now on never run (a lost task). */
    public synchronized void loseOneShots(boolean lose) {
        losing = lose;
    }

    @Override
    public synchronized Scheduled schedule(Instant at, Runnable task) {
        if (rejecting) {
            throw new java.util.concurrent.RejectedExecutionException("shutting down");
        }
        if (losing) {
            return () -> {};
        }
        return add(new Task(at.minusMillis(earlyMs), sequence++, task, null));
    }

    @Override
    public synchronized Scheduled every(Duration period, Runnable task) {
        return add(new Task(clock.instant().plus(period), sequence++, task, period));
    }

    private Scheduled add(Task scheduled) {
        tasks.add(scheduled);
        return () -> {
            synchronized (VirtualPlaybackScheduler.this) {
                scheduled.cancelled = true;
                tasks.remove(scheduled);
            }
        };
    }

    public void advance(Duration step) {
        advanceTo(clock.instant().plus(step));
    }

    /** Runs every task due by {@code target} in order, then leaves the clock at {@code target}. */
    public void advanceTo(Instant target) {
        while (true) {
            Task next;
            synchronized (this) {
                next = tasks.stream()
                        .filter(t -> !t.at.isAfter(target))
                        .min(Comparator.comparing((Task t) -> t.at).thenComparingLong(t -> t.sequence))
                        .orElse(null);
                if (next == null) {
                    break;
                }
                tasks.remove(next);
                if (next.period != null) {
                    Task again = new Task(next.at.plus(next.period), sequence++, next.task, next.period);
                    tasks.add(again);
                }
            }
            if (next.at.isAfter(clock.instant())) {
                clock.set(next.at);
            }
            next.task.run();
        }
        if (target.isAfter(clock.instant())) {
            clock.set(target);
        }
    }

    /** One-shot tasks waiting to run (periodic ones are not counted). */
    public synchronized int pending() {
        return (int) tasks.stream().filter(t -> t.period == null).count();
    }

    private static final class Task {
        final Instant at;
        final long sequence;
        final Runnable task;
        final @Nullable Duration period;
        boolean cancelled;

        Task(Instant at, long sequence, Runnable task, @Nullable Duration period) {
            this.at = at;
            this.sequence = sequence;
            this.task = task;
            this.period = period;
        }
    }
}
