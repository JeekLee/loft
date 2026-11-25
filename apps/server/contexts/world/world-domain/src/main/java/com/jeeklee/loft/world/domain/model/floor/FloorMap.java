package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.NonNull;

/**
 * Everything the server needs to know about one floor's map, as plain data. The realtime adapter builds it from the
 * floor's Tiled {@code .tmj} file (its collision, spawn, seat, door and elevator object layers); the world never parses map files.
 *
 * <p>Walk model (R22, packages/art/README.md "Walk model", binding for server and client): collision is the list of
 * rects, not tile-aligned. A cell is blocked iff its centre lies in a rect or it is outside the map; a step between
 * two 4-adjacent walkable cells is blocked iff the centre-to-centre segment intersects a rect.
 *
 * @param columns grid width in tiles
 * @param rows grid height in tiles
 * @param tileSize tile edge in world pixels (32)
 * @param collisions collision rects in world pixels (half-open)
 * @param spawns arrival points (feet), at least one
 * @param seats seat objects, ids unique on the floor
 * @param doors door objects
 * @param elevators elevator interaction areas in world pixels
 * @param studioSlots number of studio doors shown in the elevator list (0 for the hall; the floor template's doors
 *     carry {@code slot} 1-4)
 * @param booths performer regions ({@code booth} objects): walkable in the walk model, but closed to walking until
 *     M6 opens them during a performance (so they are not part of {@link #blockedCells()})
 */
@CheckReturnValue
public record FloorMap(
        @NonNull FloorInfo info,
        int columns,
        int rows,
        int tileSize,
        @NonNull List<Area> collisions,
        @NonNull List<WorldPoint> spawns,
        @NonNull List<Seat> seats,
        @NonNull List<Door> doors,
        @NonNull List<Area> elevators,
        int studioSlots,
        @NonNull List<Area> booths) {

    public FloorMap {
        if (columns <= 0 || rows <= 0 || tileSize <= 0) {
            throw new IllegalArgumentException("Floor grid must have a positive size");
        }
        if (spawns.isEmpty()) {
            throw new IllegalArgumentException("Floor " + info.id() + " has no spawn point");
        }
        if (studioSlots < 0) {
            throw new IllegalArgumentException("studioSlots must not be negative");
        }
        Set<String> seatIds = new HashSet<>();
        for (Seat seat : seats) {
            if (!seatIds.add(seat.id())) {
                throw new IllegalArgumentException("Duplicate seat id " + seat.id() + " on floor " + info.id());
            }
        }
        collisions = List.copyOf(collisions);
        spawns = List.copyOf(spawns);
        seats = List.copyOf(seats);
        doors = List.copyOf(doors);
        elevators = List.copyOf(elevators);
        booths = List.copyOf(booths);
    }

    /** A floor without booths. */
    public FloorMap(
            FloorInfo info,
            int columns,
            int rows,
            int tileSize,
            List<Area> collisions,
            List<WorldPoint> spawns,
            List<Seat> seats,
            List<Door> doors,
            List<Area> elevators,
            int studioSlots) {
        this(info, columns, rows, tileSize, collisions, spawns, seats, doors, elevators, studioSlots, List.of());
    }

    /** The same map shown as another floor (a floor template instance, a studio room). */
    public FloorMap withInfo(FloorInfo newInfo) {
        return new FloorMap(
                newInfo, columns, rows, tileSize, collisions, spawns, seats, doors, elevators, studioSlots, booths);
    }

    /** The door leading to {@code target} ({@code studio:2}, {@code public-studio:1}, {@code exit}), if any. */
    public Optional<Door> door(String target) {
        return doors.stream().filter(d -> d.target().equals(target)).findFirst();
    }

    /** True when {@code point} lies in a booth (closed to walking). */
    public boolean inBooth(WorldPoint point) {
        return booths.stream().anyMatch(booth -> booth.contains(point));
    }

    public FloorId id() {
        return info.id();
    }

    public int widthPx() {
        return columns * tileSize;
    }

    public int heightPx() {
        return rows * tileSize;
    }

    public boolean contains(WorldPoint point) {
        return point.x() >= 0 && point.y() >= 0 && point.x() < widthPx() && point.y() < heightPx();
    }

    /** Cell under {@code point} (half-open cells). */
    public Cell cellOf(WorldPoint point) {
        return new Cell(Math.floorDiv(point.x(), tileSize), Math.floorDiv(point.y(), tileSize));
    }

    public WorldPoint centreOf(Cell cell) {
        return new WorldPoint(cell.column() * tileSize + tileSize / 2, cell.row() * tileSize + tileSize / 2);
    }

    /** Blocked iff outside the map or its centre lies in a collision rect. */
    public boolean isBlocked(Cell cell) {
        if (cell.column() < 0 || cell.row() < 0 || cell.column() >= columns || cell.row() >= rows) {
            return true;
        }
        WorldPoint centre = centreOf(cell);
        return collisions.stream().anyMatch(rect -> rect.contains(centre));
    }

    /** Whether the cell under the feet is blocked. */
    public boolean isBlocked(WorldPoint point) {
        return isBlocked(cellOf(point));
    }

    /** All blocked cells inside the map, row by row (the conformance vector's {@code blockedCells}). */
    public Set<Cell> blockedCells() {
        Set<Cell> blocked = new LinkedHashSet<>();
        for (int row = 0; row < rows; row++) {
            for (int column = 0; column < columns; column++) {
                Cell cell = new Cell(column, row);
                if (isBlocked(cell)) {
                    blocked.add(cell);
                }
            }
        }
        return blocked;
    }

    /**
     * Whether the step between 4-adjacent walkable cells {@code a} and {@code b} is blocked: the closed segment
     * between their centres intersects a collision rect (thin walls block crossing without blocking either cell).
     */
    public boolean isStepBlocked(Cell a, Cell b) {
        WorldPoint from = centreOf(a);
        WorldPoint to = centreOf(b);
        return collisions.stream().anyMatch(rect -> rect.intersects(from, to));
    }

    public Optional<Seat> seat(String seatId) {
        return seats.stream().filter(s -> s.id().equals(seatId)).findFirst();
    }

    /** True when {@code point} is inside an elevator area or within {@code margin} pixels of one. */
    public boolean nearElevator(WorldPoint point, int margin) {
        return elevators.stream().anyMatch(area -> area.containsWithin(point, margin));
    }
}
