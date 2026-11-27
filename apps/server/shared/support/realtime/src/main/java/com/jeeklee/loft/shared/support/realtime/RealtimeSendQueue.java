package com.jeeklee.loft.shared.support.realtime;

import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;

/** One socket's FIFO and serialized executor drain. Adapters own bounds, drop and baseline policy.
 * Synchronize on this queue for atomic policy changes or multi-message appends; writes run outside its lock.
 */
@Slf4j
public final class RealtimeSendQueue<T> {
    private final String connectionId;
    private final Executor io;
    private final Consumer<T> sender;
    private final Supplier<Runnable> onEmpty;
    private final ArrayDeque<T> queue = new ArrayDeque<>();
    private boolean draining;

    public RealtimeSendQueue(String connectionId, Executor io, Consumer<T> sender, Supplier<Runnable> onEmpty) {
        this.connectionId = connectionId;
        this.io = io;
        this.sender = sender;
        this.onEmpty = onEmpty;
    }

    public synchronized int depth() {
        return queue.size();
    }

    public synchronized void append(T entry) {
        queue.addLast(entry);
    }

    public synchronized void removeIf(Predicate<T> predicate) {
        queue.removeIf(predicate);
    }

    public synchronized void clear() {
        queue.clear();
    }
    /** Reserve under the same lock as the append and overflow policy, then call drainAsync outside that lock. */
    public synchronized boolean reserveDrain() {
        if (draining || queue.isEmpty()) return false;
        draining = true;
        return true;
    }

    public void drainAsync() {
        try {
            io.execute(this::drain);
        } catch (RejectedExecutionException e) {
            synchronized (this) {
                draining = false;
            }
        }
    }

    private void drain() {
        Runnable completed;
        while (true) {
            T next;
            synchronized (this) {
                next = queue.pollFirst();
                if (next == null) {
                    draining = false;
                    completed = onEmpty.get();
                    break;
                }
            }
            try {
                sender.accept(next);
            } catch (RuntimeException e) {
                log.debug("Could not send to realtime socket {}", connectionId, e);
            }
        }
        completed.run();
    }
}
