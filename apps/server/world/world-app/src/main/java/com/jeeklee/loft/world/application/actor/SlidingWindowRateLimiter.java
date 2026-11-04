package com.jeeklee.loft.world.application.actor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * At most {@code limit} accepted events in any {@code window} (sliding log: an event at {@code t} frees its slot at
 * {@code t + window}). Rejected attempts do not count. Not thread-safe: owned by the world actor.
 */
final class SlidingWindowRateLimiter {

    private final int limit;
    private final Duration window;
    private final Deque<Instant> accepted = new ArrayDeque<>();

    SlidingWindowRateLimiter(int limit, Duration window) {
        this.limit = limit;
        this.window = window;
    }

    boolean tryAcquire(Instant now) {
        Instant windowStart = now.minus(window);
        while (!accepted.isEmpty() && !accepted.peekFirst().isAfter(windowStart)) {
            accepted.pollFirst();
        }
        if (accepted.size() >= limit) {
            return false;
        }
        accepted.addLast(now);
        return true;
    }
}
