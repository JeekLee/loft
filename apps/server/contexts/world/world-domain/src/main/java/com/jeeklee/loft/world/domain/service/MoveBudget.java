package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Duration;
import java.time.Instant;
import lombok.NonNull;

/**
 * How far a member may still move right now (pixels), as of {@code at}. Immutable: {@link #refilledAt} and
 * {@link #spend} return new values. Starts empty whenever the server places the avatar (join, resume, elevator,
 * sit), so a fresh position never comes with banked distance.
 */
@CheckReturnValue
public record MoveBudget(double available, @NonNull Instant at) {

    public MoveBudget {
        if (available < 0) {
            throw new IllegalArgumentException("Budget must not be negative");
        }
    }

    public static MoveBudget empty(Instant now) {
        return new MoveBudget(0, now);
    }

    /** Refilled for the time since {@link #at} (a clock going backwards refills nothing), capped at the capacity. */
    public MoveBudget refilledAt(Instant now, MovementRules rules) {
        double seconds = MovementRules.seconds(Duration.between(at, now));
        double refilled = Math.min(rules.capacity(), available + rules.refillPerSecond() * seconds);
        return new MoveBudget(Math.max(available, refilled), now.isAfter(at) ? now : at);
    }

    public boolean covers(double distance) {
        return distance <= available;
    }

    public MoveBudget spend(double distance) {
        if (!covers(distance)) {
            throw new IllegalArgumentException("Budget does not cover " + distance);
        }
        return new MoveBudget(available - distance, at);
    }
}
