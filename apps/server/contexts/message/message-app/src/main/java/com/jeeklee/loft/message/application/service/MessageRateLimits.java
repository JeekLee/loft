package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.common.UserId;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Ruling R9: sends 10 per rolling 60 s per sender, recipient lookups 30 per rolling 60 s per user; ruling R28: send
 * requests (any outcome) 60 per rolling 60 s per user. In memory (single
 * instance, ADR-0002; a restart forgets), with the injected clock. Each user's window holds at most its limit, and an
 * emptied window is dropped, so memory stays bounded by active users.
 */
@Component
public class MessageRateLimits {
    static final int SENDS = 10;
    static final int LOOKUPS = 30;
    /** Ruling R28: a coarse budget of send requests, whatever their outcome (refusals and replays included). */
    static final int SEND_REQUESTS = 60;

    static final Duration WINDOW = Duration.ofSeconds(60);

    private final Clock clock;
    private final Map<UserId, Deque<Instant>> sends = new ConcurrentHashMap<>();
    private final Map<UserId, Deque<Instant>> lookups = new ConcurrentHashMap<>();
    private final Map<UserId, Deque<Instant>> requests = new ConcurrentHashMap<>();

    public MessageRateLimits(Clock clock) {
        this.clock = clock;
    }

    /** Takes one send permit; empty when allowed, else how long until the next one frees up. */
    public Optional<Duration> trySend(UserId sender) {
        return take(sends, sender, SENDS);
    }

    /** Takes one send-request permit (60 per rolling minute), before anything else is checked. */
    public Optional<Duration> trySendRequest(UserId sender) {
        return take(requests, sender, SEND_REQUESTS);
    }

    public Optional<Duration> tryLookup(UserId user) {
        return take(lookups, user, LOOKUPS);
    }

    private Optional<Duration> take(Map<UserId, Deque<Instant>> windows, UserId user, int limit) {
        Instant now = clock.instant();
        Duration[] wait = {null};
        windows.compute(user, (key, window) -> {
            Deque<Instant> w = window == null ? new ArrayDeque<>() : window;
            while (!w.isEmpty() && !w.peekFirst().isAfter(now.minus(WINDOW))) w.pollFirst();
            if (w.size() >= limit) {
                wait[0] = Duration.between(now, w.peekFirst().plus(WINDOW));
            } else {
                w.addLast(now);
            }
            return w;
        });
        windows.computeIfPresent(user, (key, w) -> w.isEmpty() ? null : w);
        return Optional.ofNullable(wait[0]);
    }
}
