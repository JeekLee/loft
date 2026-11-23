package com.jeeklee.loft.world.application.support;

import com.jeeklee.loft.world.application.port.WorldScheduler;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Runs fixed-rate tasks on the test thread while {@link #advance} moves the {@link VirtualClock}: the clock steps
 * to each due time in order and the due task runs there, so ticks see exact times.
 */
public final class VirtualScheduler implements WorldScheduler {

    private final VirtualClock clock;
    private final List<Task> tasks = new ArrayList<>();

    public VirtualScheduler(VirtualClock clock) {
        this.clock = clock;
    }

    @Override
    public Cancellable scheduleAtFixedRate(Duration period, Runnable action) {
        Task task = new Task(period, action, clock.instant().plus(period));
        tasks.add(task);
        return () -> tasks.remove(task);
    }

    public int scheduledCount() {
        return tasks.size();
    }

    public void advance(Duration duration) {
        Instant target = clock.instant().plus(duration);
        while (true) {
            Optional<Task> next =
                    tasks.stream().filter(t -> !t.due.isAfter(target)).min(Comparator.comparing((Task t) -> t.due));
            if (next.isEmpty()) {
                break;
            }
            Task task = next.get();
            clock.set(task.due);
            task.due = task.due.plus(task.period);
            task.action.run();
        }
        clock.set(target);
    }

    private static final class Task {
        final Duration period;
        final Runnable action;
        Instant due;

        Task(Duration period, Runnable action, Instant due) {
            this.period = period;
            this.action = action;
            this.due = due;
        }
    }
}
