package com.jeeklee.loft.shared.support.realtime;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.web.socket.CloseStatus;

/** Dormant: PR 4 must arm after registration, cancel on close, and guard every inbound frame. */
public final class AuthSocketExpiry implements AutoCloseable {
    public static final CloseStatus AUTH_EXPIRED = new CloseStatus(4410, "AUTH_EXPIRED");
    private final Clock clock;
    private final Instant expiresAt;
    private final Runnable enqueueClose;
    private final Scheduler scheduler;
    private final AtomicBoolean closed = new AtomicBoolean();
    private Runnable cancel = () -> {};

    @FunctionalInterface
    public interface Scheduler {
        /** Must enqueue, never invoke inline; returns cancellation. */
        Runnable schedule(Duration delay, Runnable task);
    }

    public AuthSocketExpiry(Clock clock, Instant expiresAt, Runnable enqueueClose, Scheduler scheduler) {
        this.clock = clock;
        this.expiresAt = expiresAt;
        this.enqueueClose = enqueueClose;
        this.scheduler = scheduler;
    }

    public synchronized void arm() {
        cancel.run();
        if (beforeFrame()) {
            Duration remaining = Duration.between(clock.instant(), expiresAt);
            cancel = scheduler.schedule(remaining.isNegative() ? Duration.ZERO : remaining, this::onTimer);
        }
    }

    /** Exact exp boundary, no sweep grace or dependency call. False means discard the frame. */
    public boolean beforeFrame() {
        if (closed.get()) return false;
        if (!clock.instant().isBefore(expiresAt)) {
            if (closed.compareAndSet(false, true)) enqueueClose.run();
            return false;
        }
        return true;
    }

    private void onTimer() {
        // A wall-clock adjustment or early scheduler invocation must not lose the deadline.
        arm();
    }

    @Override
    public synchronized void close() {
        closed.set(true);
        cancel.run();
    }
}
