package com.jeeklee.loft.shared.support.realtime;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Per-socket inbound frame budget (final review I1, Ruling R34): a token bucket of {@code ratePerSecond} frames per
 * second holding at most {@code burst}. Every frame a socket sends, Ping and undecodable ones included, spends one
 * token before it is decoded; without a token it is dropped. The socket hears about it once per second ({@link
 * Verdict#DROP_AND_NOTIFY}, the caller sends {@code WLD-004}), and a socket that stays over the budget for {@code
 * closeAfter} (no quiet second in between) is closed ({@link Verdict#CLOSE}, once; 1008). Thread-safe; the entry of a
 * closed socket is removed with {@link #forget}.
 */
@RequiredArgsConstructor
public final class InboundBudget {

    /** What to do with one frame. */
    public enum Verdict {
        ACCEPT,
        DROP,
        /** Drop, and tell the socket it is over the budget (the first drop of a second). */
        DROP_AND_NOTIFY,
        /** Drop and close the socket: it has been over the budget for too long. Returned once per socket. */
        CLOSE
    }

    private static final Duration NOTICE_WINDOW = Duration.ofSeconds(1);

    private final double ratePerSecond;
    private final int burst;
    private final Duration closeAfter;
    private final Clock clock;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public Verdict admit(String socketId) {
        Instant now = clock.instant();
        Bucket bucket = buckets.computeIfAbsent(socketId, id -> new Bucket(burst, now));
        synchronized (bucket) {
            return bucket.admit(now);
        }
    }

    public void forget(String socketId) {
        buckets.remove(socketId);
    }

    private final class Bucket {
        private double tokens;
        private Instant refilledAt;
        /** When the current run of drops started; a quiet second (no drop) ends the run. */
        private @Nullable Instant overSince;

        private @Nullable Instant lastDrop;
        private @Nullable Instant lastNotice;
        private boolean closed;

        Bucket(int tokens, Instant now) {
            this.tokens = tokens;
            this.refilledAt = now;
        }

        Verdict admit(Instant now) {
            if (closed) {
                return Verdict.DROP;
            }
            long elapsedNanos = Duration.between(refilledAt, now).toNanos();
            if (elapsedNanos > 0) {
                tokens = Math.min(burst, tokens + elapsedNanos * ratePerSecond / 1e9);
                refilledAt = now;
            }
            if (tokens >= 1) {
                tokens -= 1;
                return Verdict.ACCEPT;
            }
            if (overSince == null
                    || lastDrop == null
                    || !lastDrop.plus(NOTICE_WINDOW).isAfter(now)) {
                overSince = now;
            }
            lastDrop = now;
            if (!overSince.plus(closeAfter).isAfter(now)) {
                closed = true;
                return Verdict.CLOSE;
            }
            if (lastNotice == null || !lastNotice.plus(NOTICE_WINDOW).isAfter(now)) {
                lastNotice = now;
                return Verdict.DROP_AND_NOTIFY;
            }
            return Verdict.DROP;
        }
    }

    public static InboundBudget create(int ratePerSecond, int burst, Duration closeAfter, Clock clock) {

        if (ratePerSecond < 1 || burst < 1) {
            throw new IllegalArgumentException("The inbound budget needs a positive rate and burst");
        }
        return new InboundBudget(ratePerSecond, burst, closeAfter, clock);
    }
}
