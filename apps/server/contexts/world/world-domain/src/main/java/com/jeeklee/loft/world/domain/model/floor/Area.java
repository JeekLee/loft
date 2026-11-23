package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.world.domain.model.common.WorldPoint;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/**
 * An axis-aligned rectangle in world pixels as the half-open region {@code [x, x+width) x [y, y+height)} (left/top
 * edge inside, right/bottom edge outside): the walk model's collision rect (packages/art/README.md "Walk model").
 */
@CheckReturnValue
public record Area(int x, int y, int width, int height) {

    public Area {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Area must have a positive size");
        }
    }

    public boolean contains(double px, double py) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    public boolean contains(WorldPoint point) {
        return contains(point.x(), point.y());
    }

    /** True when {@code point} lies inside this area grown by {@code margin} pixels on every side. */
    public boolean containsWithin(WorldPoint point, int margin) {
        return point.x() >= x - margin
                && point.x() < x + width + margin
                && point.y() >= y - margin
                && point.y() < y + height + margin;
    }

    /**
     * True when some point of the closed segment {@code a..b} lies in this (half-open) area. Clips the segment to
     * the closed rectangle (Liang-Barsky), then tests the midpoint of the clipped part: a clipped part lying only on
     * the right or bottom edge is outside the half-open area, anything else has a point inside.
     */
    public boolean intersects(WorldPoint a, WorldPoint b) {
        double dx = (double) b.x() - a.x();
        double dy = (double) b.y() - a.y();
        double[] t = {0.0, 1.0};
        if (!clip(-dx, a.x() - x, t)
                || !clip(dx, (double) x + width - a.x(), t)
                || !clip(-dy, a.y() - y, t)
                || !clip(dy, (double) y + height - a.y(), t)) {
            return false;
        }
        double mid = (t[0] + t[1]) / 2;
        return contains(a.x() + dx * mid, a.y() + dy * mid);
    }

    /**
     * Where the segment {@code a..b}, starting inside this area, last touches the closed rectangle: the fraction
     * {@code t} in {@code [0, 1]} of the way from {@code a} to {@code b} (1 when it never leaves).
     */
    public double exitFraction(WorldPoint a, WorldPoint b) {
        double dx = (double) b.x() - a.x();
        double dy = (double) b.y() - a.y();
        double[] t = {0.0, 1.0};
        // Every edge must narrow the interval, so no short-circuiting. A start outside the rectangle leaves at once.
        boolean touches = clip(-dx, a.x() - x, t);
        touches = clip(dx, (double) x + width - a.x(), t) && touches;
        touches = clip(-dy, a.y() - y, t) && touches;
        touches = clip(dy, (double) y + height - a.y(), t) && touches;
        return touches ? t[1] : 0;
    }

    private static boolean clip(double p, double q, double[] t) {
        if (p == 0) {
            return q >= 0;
        }
        double r = q / p;
        if (p < 0) {
            if (r > t[1]) {
                return false;
            }
            t[0] = Math.max(t[0], r);
        } else {
            if (r < t[0]) {
                return false;
            }
            t[1] = Math.min(t[1], r);
        }
        return true;
    }
}
