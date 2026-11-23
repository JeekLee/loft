package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;

import java.util.List;

/**
 * A 10 x 8 tile floor (320 x 256 px, tiles of 32 px). Collision rects: a wall over column 5 except the bottom row
 * ({@code [160,192) x [0,224)}), a stool block over cell (3, 4) holding seat {@code stool-1}, an 8-px glass strip
 * {@code [248,256) x [0,96)} between columns 7 and 8 (rows 0-2), and two blocks touching only at the corner (288, 224):
 * cells (9, 6) and (8, 7); the shared corner point lies in neither half-open rect.
 */
public final class TestFloorMaps {

    private TestFloorMaps() {}

    /** Like {@link #hall()} but the stool block is a counter over cells (2..4, 4) with the seat in its middle. */
    public static FloorMap withCounter() {
        FloorMap hall = hall();
        List<Area> rects = new java.util.ArrayList<>(hall.collisions());
        rects.set(1, new Area(64, 128, 96, 32));
        return new FloorMap(
                hall.info(),
                hall.columns(),
                hall.rows(),
                hall.tileSize(),
                rects,
                hall.spawns(),
                hall.seats(),
                hall.doors(),
                hall.elevators(),
                hall.studioSlots());
    }

    /** Like {@link #hall()} with one booth (closed to walking). */
    public static FloorMap withBooth(Area booth) {
        FloorMap hall = hall();
        return new FloorMap(
                hall.info(),
                hall.columns(),
                hall.rows(),
                hall.tileSize(),
                hall.collisions(),
                hall.spawns(),
                hall.seats(),
                hall.doors(),
                hall.elevators(),
                hall.studioSlots(),
                List.of(booth));
    }

    public static FloorMap hall() {
        return new FloorMap(
                new FloorInfo(new FloorId("1"), 1, "hall-1f"),
                10,
                8,
                32,
                List.of(
                        new Area(160, 0, 32, 224),
                        new Area(96, 128, 32, 32),
                        new Area(248, 0, 8, 96),
                        new Area(288, 192, 32, 32),
                        new Area(256, 224, 32, 32)),
                List.of(new WorldPoint(48, 48), new WorldPoint(80, 48)),
                List.of(new Seat("7", new WorldPoint(112, 144), Facing.UP, "bar")),
                List.of(new Door("door-1", "studio:1", new Area(64, 0, 32, 32), 1)),
                List.of(new Area(0, 192, 64, 64)),
                0);
    }
}
