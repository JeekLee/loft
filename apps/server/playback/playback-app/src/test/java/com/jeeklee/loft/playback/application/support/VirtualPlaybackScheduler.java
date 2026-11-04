package com.jeeklee.loft.playback.application.support;

import com.jeeklee.loft.playback.application.port.PlaybackScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A {@link PlaybackScheduler} on a virtual clock: nothing runs until the test advances time; then every task due
 * by the target runs in time order (on the test thread) with the clock set to its due time, including tasks the
 * running ones schedule.
 */
public final class VirtualPlaybackScheduler implements PlaybackScheduler {

    private final MutableClock clock;
    private final List<Task> tasks = new ArrayList<>();
    private long sequence;

    public VirtualPlaybackScheduler(MutableClock clock) {
        this.clock = clock;
    }

    @Override
    public synchronized Scheduled schedule(Instant at, Runnable task) {
        Task scheduled = new Task(at, sequence++, task);
        tasks.add(scheduled);
        return () -> {
            synchronized (VirtualPlaybackScheduler.this) {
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
                        .filter(t -> !t.at().isAfter(target))
                        .min(Comparator.comparing(Task::at).thenComparingLong(Task::sequence))
                        .orElse(null);
                if (next == null) {
                    break;
                }
                tasks.remove(next);
            }
            if (next.at().isAfter(clock.instant())) {
                clock.set(next.at());
            }
            next.task().run();
        }
        if (target.isAfter(clock.instant())) {
            clock.set(target);
        }
    }

    public synchronized int pending() {
        return tasks.size();
    }

    private record Task(Instant at, long sequence, Runnable task) {}
}
