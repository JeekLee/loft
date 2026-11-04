package com.jeeklee.loft.world.domain.service;

import java.time.Duration;

/**
 * Speed limit for moves: {@code pixelsPerSecond x slack x elapsed + jitterAllowancePx}, measured from the last
 * accepted position and its time.
 *
 * @param pixelsPerSecond walking speed (4 tiles/s = 128 px/s)
 * @param slack multiplier for timing noise (1.2 = +20%)
 * @param jitterAllowancePx fixed extra distance so moves that arrive bunched (network jitter: two messages sent
 *     50 ms apart arriving 5 ms apart) are not corrected; far below a tile, so teleports and wall jumps still fail
 */
public record MovementRules(double pixelsPerSecond, double slack, double jitterAllowancePx) {

    public static final int TILE_SIZE_PX = 32;

    public MovementRules {
        if (pixelsPerSecond <= 0 || slack < 1 || jitterAllowancePx < 0) {
            throw new IllegalArgumentException("Invalid movement rules");
        }
    }

    public static MovementRules defaults() {
        return new MovementRules(4.0 * TILE_SIZE_PX, 1.2, TILE_SIZE_PX / 2.0);
    }

    /** Farthest accepted distance after {@code elapsed} (negative elapsed counts as zero). */
    public double allowedDistance(Duration elapsed) {
        double seconds = Math.max(0, elapsed.toNanos()) / 1_000_000_000.0;
        return pixelsPerSecond * slack * seconds + jitterAllowancePx;
    }
}
