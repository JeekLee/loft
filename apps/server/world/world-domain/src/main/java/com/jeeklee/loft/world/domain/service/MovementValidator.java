package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.Area;
import com.jeeklee.loft.world.domain.model.Cell;
import com.jeeklee.loft.world.domain.model.FloorMap;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.time.Duration;
import java.time.Instant;

/**
 * Checks a move from the last accepted position against the floor's walk model (R22):
 *
 * <ol>
 *   <li>the target is inside the map;
 *   <li>the distance is within the speed limit ({@link MovementRules});
 *   <li>the swept segment does not intersect a collision rect (thin walls included), ignoring rects that contain
 *       the start point (seats are on solid furniture, standing up must work);
 *   <li>every cell the segment passes through after the start cell is walkable; where the segment crosses a grid
 *       corner exactly, both side cells must be walkable too (no squeezing diagonally between two blocked cells).
 * </ol>
 *
 * Diagonal moves are allowed and measured by straight-line distance.
 */
public final class MovementValidator {

    private final MovementRules rules;

    public MovementValidator(MovementRules rules) {
        this.rules = rules;
    }

    public MoveVerdict check(FloorMap map, WorldPoint from, Instant fromAt, WorldPoint to, Instant now) {
        if (!map.contains(to)) {
            return MoveVerdict.OUT_OF_BOUNDS;
        }
        if (from.distanceTo(to) > rules.allowedDistance(Duration.between(fromAt, now))) {
            return MoveVerdict.TOO_FAST;
        }
        for (Area rect : map.collisions()) {
            if (!rect.contains(from) && rect.intersects(from, to)) {
                return MoveVerdict.BLOCKED;
            }
        }
        return passesBlockedCell(map, from, to) ? MoveVerdict.BLOCKED : MoveVerdict.ACCEPTED;
    }

    /** Exact grid traversal (integer arithmetic, half-open cells) from the start cell to the target cell. */
    private static boolean passesBlockedCell(FloorMap map, WorldPoint from, WorldPoint to) {
        int size = map.tileSize();
        Cell start = map.cellOf(from);
        Cell end = map.cellOf(to);
        int cx = start.column();
        int cy = start.row();
        long adx = Math.abs((long) to.x() - from.x());
        long ady = Math.abs((long) to.y() - from.y());
        int stepX = Integer.signum(to.x() - from.x());
        int stepY = Integer.signum(to.y() - from.y());
        while (cx != end.column() || cy != end.row()) {
            boolean crossX = cx != end.column();
            boolean crossY = cy != end.row();
            // Distance to the next boundary, compared as crossing times nx/adx vs ny/ady by cross-multiplying.
            long nx = crossX ? Math.abs((long) (stepX > 0 ? (cx + 1) * size : cx * size) - from.x()) : 0;
            long ny = crossY ? Math.abs((long) (stepY > 0 ? (cy + 1) * size : cy * size) - from.y()) : 0;
            int order = !crossX ? 1 : !crossY ? -1 : Long.compare(nx * ady, ny * adx);
            if (order == 0) {
                if (map.isBlocked(new Cell(cx + stepX, cy)) || map.isBlocked(new Cell(cx, cy + stepY))) {
                    return true;
                }
                cx += stepX;
                cy += stepY;
            } else if (order < 0) {
                cx += stepX;
            } else {
                cy += stepY;
            }
            if (map.isBlocked(new Cell(cx, cy))) {
                return true;
            }
        }
        return false;
    }
}
