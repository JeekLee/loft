package com.jeeklee.loft.world.domain.service;

import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;

/**
 * Checks one move from the authoritative position against the speed budget and the floor's walk model (R22,
 * packages/art/README.md "Walk model"):
 *
 * <ol>
 *   <li>the target is inside the map (else OUT_OF_BOUNDS);
 *   <li>the straight-line distance is covered by the member's {@link MoveBudget} (else TOO_FAST);
 *   <li>the target is not inside a collision rect and its cell is walkable;
 *   <li>the swept segment does not intersect a collision rect (thin walls included);
 *   <li>the cells the segment passes are linked by walk-model steps: every cell walkable, every 4-neighbour step
 *       unblocked, and where the segment crosses a grid corner exactly (a diagonal) both orthogonal routes around it
 *       are free (both side cells walkable and all four steps unblocked).
 * </ol>
 *
 * <p>Standing up from a seat ({@code fromSeat}: the start point is a seat point, which may lie on solid furniture):
 * the rect holding the start point is exempt only until the segment leaves it, and it must leave within the seat
 * cell; the first step out of the seat cell is exempt from the step check (its centre segment starts in the rect).
 */
public final class MovementValidator {

    public MoveVerdict check(FloorMap map, WorldPoint from, WorldPoint to, MoveBudget budget, boolean fromSeat) {
        return check(map, from, to, budget, fromSeat, false);
    }

    public MoveVerdict check(
            FloorMap map, WorldPoint from, WorldPoint to, MoveBudget budget, boolean fromSeat, boolean performer) {
        if (performer && map.booths().stream().noneMatch(b -> b.contains(from) && b.contains(to))) {
            return MoveVerdict.BLOCKED;
        }
        if (!map.contains(to)) {
            return MoveVerdict.OUT_OF_BOUNDS;
        }
        if (!budget.covers(from.distanceTo(to))) {
            return MoveVerdict.TOO_FAST;
        }
        if (map.isBlocked(to) || map.collisions().stream().anyMatch(rect -> rect.contains(to))) {
            return MoveVerdict.BLOCKED;
        }
        for (Area booth : map.booths()) {
            if (!performer && (booth.contains(to) || (!booth.contains(from) && booth.intersects(from, to)))) {
                return MoveVerdict.BLOCKED; // closed until M6 opens the booth for a performance
            }
        }
        Cell start = map.cellOf(from);
        for (Area rect : map.collisions()) {
            if (!rect.contains(from)) {
                if (rect.intersects(from, to)) {
                    return MoveVerdict.BLOCKED;
                }
            } else if (!fromSeat || !leavesWithinCell(map, rect, start, from, to)) {
                return MoveVerdict.BLOCKED;
            }
        }
        return followsSteps(map, from, to, fromSeat) ? MoveVerdict.ACCEPTED : MoveVerdict.BLOCKED;
    }

    private static boolean leavesWithinCell(FloorMap map, Area rect, Cell cell, WorldPoint from, WorldPoint to) {
        double t = rect.exitFraction(from, to);
        double ex = from.x() + (to.x() - from.x()) * t;
        double ey = from.y() + (to.y() - from.y()) * t;
        int size = map.tileSize();
        double left = (double) cell.column() * size;
        double top = (double) cell.row() * size;
        return ex >= left && ex <= left + size && ey >= top && ey <= top + size;
    }

    /** Exact grid traversal (integer arithmetic, half-open cells) checking cells and steps on the way. */
    private static boolean followsSteps(FloorMap map, WorldPoint from, WorldPoint to, boolean fromSeat) {
        int size = map.tileSize();
        Cell end = map.cellOf(to);
        Cell current = map.cellOf(from);
        boolean firstStep = true;
        long adx = Math.abs((long) to.x() - from.x());
        long ady = Math.abs((long) to.y() - from.y());
        int stepX = Integer.signum(to.x() - from.x());
        int stepY = Integer.signum(to.y() - from.y());
        while (!current.equals(end)) {
            int cx = current.column();
            int cy = current.row();
            boolean crossX = cx != end.column();
            boolean crossY = cy != end.row();
            // Distance to the next boundary, compared as crossing times nx/adx vs ny/ady by cross-multiplying.
            long nx = crossX ? Math.abs((long) (stepX > 0 ? (cx + 1) * size : cx * size) - from.x()) : 0;
            long ny = crossY ? Math.abs((long) (stepY > 0 ? (cy + 1) * size : cy * size) - from.y()) : 0;
            int order = !crossX ? 1 : !crossY ? -1 : Long.compare(nx * ady, ny * adx);
            boolean exempt = firstStep && fromSeat;
            Cell next;
            if (order == 0) {
                next = new Cell(cx + stepX, cy + stepY);
                Cell side1 = new Cell(cx + stepX, cy);
                Cell side2 = new Cell(cx, cy + stepY);
                if (!free(map, current, side1, exempt)
                        || !free(map, side1, next, false)
                        || !free(map, current, side2, exempt)
                        || !free(map, side2, next, false)) {
                    return false;
                }
            } else {
                next = order < 0 ? new Cell(cx + stepX, cy) : new Cell(cx, cy + stepY);
                if (!free(map, current, next, exempt)) {
                    return false;
                }
            }
            current = next;
            firstStep = false;
        }
        return true;
    }

    /** A 4-neighbour step into a walkable cell that the walk model does not block. */
    private static boolean free(FloorMap map, Cell from, Cell to, boolean exemptStep) {
        return !map.isBlocked(to) && (exemptStep || !map.isStepBlocked(from, to));
    }
}
