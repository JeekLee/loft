package com.jeeklee.loft.world.domain.model.common;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/**
 * A point in world pixels of a floor map: origin top-left, x right, y down. Positions are the avatar's feet
 * (bottom-center), the point checked against the collision grid (see {@code world.proto}).
 */
@CheckReturnValue
public record WorldPoint(int x, int y) {

    public double distanceTo(WorldPoint other) {
        return Math.hypot((double) other.x - x, (double) other.y - y);
    }
}
