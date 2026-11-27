package com.jeeklee.loft.shared.support.realtime;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;

/**
 * Per-socket rate limit for world commands the actor answers with work but does not limit itself ({@code
 * RequestSnapshot} builds a whole floor snapshot, {@code ListFloors} the floor list, and a socket need not have joined
 * to ask): at most {@code limit} per command kind per second on one socket (sliding window). Thread-safe; the entry of
 * a closed socket is removed with {@link #forget}.
 */
@RequiredArgsConstructor
public final class SocketCommandThrottle {

    private static final Duration WINDOW = Duration.ofSeconds(1);

    private final int limit;
    private final Clock clock;
    private final Map<String, Deque<Instant>> windows = new ConcurrentHashMap<>();

    /** True when the socket may send one more {@code kind} now (and counts it); rejected attempts do not count. */
    public boolean tryAcquire(String socketId, Enum<?> kind) {
        Instant now = clock.instant();
        Deque<Instant> window = windows.computeIfAbsent(socketId + "/" + kind.name(), k -> new ArrayDeque<>());
        synchronized (window) {
            Instant start = now.minus(WINDOW);
            while (!window.isEmpty() && !window.peekFirst().isAfter(start)) {
                window.pollFirst();
            }
            if (window.size() >= limit) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    public void forget(String socketId) {
        windows.keySet().removeIf(key -> key.startsWith(socketId + "/"));
    }
}
