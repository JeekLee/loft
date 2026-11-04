package com.jeeklee.loft.api.config;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * Per-user sliding-window call counter behind {@link com.jeeklee.loft.shared.ratelimit.RateLimited} (ruling R11): a
 * call is allowed when fewer than {@code permits} allowed calls of the same user and key happened in the last {@code
 * window}. Refused calls do not count. Time comes from the injected {@link Clock}.
 *
 * <p>Memory is bounded: one window per (user, key) holds at most {@code permits} timestamps, idle windows (whose
 * newest call has left the window) are swept every {@value #SWEEP_EVERY} calls and whenever the map is full, and the
 * map holds about {@code maxTrackedKeys} windows at most (concurrent first calls may overshoot it slightly). When it is full of active windows a new key is let
 * through untracked (fail open, logged): refusing would lock out honest users, and filling it takes that many
 * logged-in accounts, which the Google login already makes expensive.
 */
@Slf4j
final class HttpRateLimiter {

    static final int SWEEP_EVERY = 1024;

    private final Clock clock;
    private final int maxTrackedKeys;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
    private final AtomicInteger callsSinceSweep = new AtomicInteger();

    HttpRateLimiter(Clock clock, int maxTrackedKeys) {
        if (maxTrackedKeys < 1) {
            throw new IllegalArgumentException("maxTrackedKeys must be positive");
        }
        this.clock = clock;
        this.maxTrackedKeys = maxTrackedKeys;
    }

    /**
     * Counts one call of {@code user} against the budget {@code key}.
     *
     * @return empty when allowed; otherwise how long until the oldest counted call leaves the window
     */
    Optional<Duration> acquire(String user, String key, int permits, Duration window) {
        if (permits < 1 || window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("permits and window must be positive");
        }
        long now = clock.millis();
        long windowMillis = window.toMillis();
        if (callsSinceSweep.incrementAndGet() >= SWEEP_EVERY) {
            callsSinceSweep.set(0);
            sweep(now);
        }
        String id = user + '\u0000' + key;
        if (!windows.containsKey(id) && windows.size() >= maxTrackedKeys) {
            sweep(now);
            if (windows.size() >= maxTrackedKeys) {
                log.warn(
                        "Rate limiter is tracking {} active budgets; letting a new one through untracked",
                        maxTrackedKeys);
                return Optional.empty();
            }
        }
        Duration[] wait = {null};
        windows.compute(id, (k, existing) -> {
            Window current = existing == null ? new Window(windowMillis) : existing;
            wait[0] = current.tryAcquire(now, permits, windowMillis);
            return current;
        });
        return Optional.ofNullable(wait[0]);
    }

    /** Forgets every budget (tests: a fresh limiter per integration test, V3 review m5). */
    void clear() {
        windows.clear();
    }

    /** Number of (user, key) windows held now. */
    int trackedKeys() {
        return windows.size();
    }

    private void sweep(long now) {
        // computeIfPresent per key: atomic with a concurrent acquire of the same key.
        for (String id : windows.keySet()) {
            windows.computeIfPresent(id, (k, window) -> window.idle(now) ? null : window);
        }
    }

    /** Allowed call times of one (user, key), oldest first. Only touched inside the map's per-key compute. */
    private static final class Window {
        private final ArrayDeque<Long> calls = new ArrayDeque<>();
        private long windowMillis;

        Window(long windowMillis) {
            this.windowMillis = windowMillis;
        }

        @Nullable
        Duration tryAcquire(long now, int permits, long windowMillis) {
            this.windowMillis = windowMillis;
            while (!calls.isEmpty() && calls.peekFirst() <= now - windowMillis) {
                calls.pollFirst();
            }
            if (calls.size() < permits) {
                calls.addLast(now);
                return null;
            }
            long oldest = calls.peekFirst();
            return Duration.ofMillis(oldest + windowMillis - now);
        }

        boolean idle(long now) {
            Long newest = calls.peekLast();
            return newest == null || newest <= now - windowMillis;
        }
    }
}
