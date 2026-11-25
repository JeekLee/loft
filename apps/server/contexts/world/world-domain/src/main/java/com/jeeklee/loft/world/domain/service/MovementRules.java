package com.jeeklee.loft.world.domain.service;

import java.time.Duration;
import lombok.NonNull;

/**
 * Speed limit for moves as a per-member distance budget (token bucket, R28): the budget refills at
 * {@code pixelsPerSecond x slack} up to {@link #capacity()} = {@code burst} worth of travel, and every accepted move
 * spends its straight-line distance. Idle time never banks more than one burst, and splitting a walk into many tiny
 * messages adds no slack, so a teleport or a sprint fails either way; the burst absorbs network bunching (moves
 * sent 50 ms apart that arrive together).
 *
 * @param pixelsPerSecond walking speed (4 tiles/s = 128 px/s)
 * @param slack refill multiplier for timing noise (1.2 = +20%)
 * @param burst how much travel time the budget can hold (0.5 s ≈ 77 px)
 */
public record MovementRules(
        double pixelsPerSecond, double slack, @NonNull Duration burst) {

    public static final int TILE_SIZE_PX = 32;

    public MovementRules {
        if (pixelsPerSecond <= 0 || slack < 1 || burst.isNegative() || burst.isZero()) {
            throw new IllegalArgumentException("Invalid movement rules");
        }
    }

    public static MovementRules defaults() {
        return new MovementRules(4.0 * TILE_SIZE_PX, 1.2, Duration.ofMillis(500));
    }

    /** Budget refill in pixels per second. */
    public double refillPerSecond() {
        return pixelsPerSecond * slack;
    }

    /** Most pixels the budget can hold. */
    public double capacity() {
        return refillPerSecond() * seconds(burst);
    }

    static double seconds(Duration duration) {
        return Math.max(0, duration.toNanos()) / 1_000_000_000.0;
    }
}
