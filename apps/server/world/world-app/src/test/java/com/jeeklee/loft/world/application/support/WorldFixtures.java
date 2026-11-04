package com.jeeklee.loft.world.application.support;

import com.jeeklee.loft.world.domain.model.Appearance;
import com.jeeklee.loft.world.domain.model.Area;
import com.jeeklee.loft.world.domain.model.ConnectionId;
import com.jeeklee.loft.world.domain.model.Door;
import com.jeeklee.loft.world.domain.model.Facing;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import com.jeeklee.loft.world.domain.model.FloorMap;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import com.jeeklee.loft.world.domain.model.Profile;
import com.jeeklee.loft.world.domain.model.Seat;
import com.jeeklee.loft.world.domain.model.WorldPoint;
import java.util.List;

/**
 * Test floors: 10 x 8 tiles of 32 px (320 x 256 px). Collision rects: a wall over column 5 except the bottom row and a block over
 * cell (3, 4) holding seat {@code stool-1} at (112, 144); seat {@code stool-2} at (48, 112) is on a walkable
 * cell. The elevator area is cells (0..1, 6..7). Spawns (48, 48) and (80, 48); floor 2 has 4 studio slots.
 */
public final class WorldFixtures {

    public static final FloorId FLOOR_1 = new FloorId("1");
    public static final FloorId FLOOR_2 = new FloorId("2");
    public static final WorldPoint SPAWN_A = new WorldPoint(48, 48);
    public static final WorldPoint SPAWN_B = new WorldPoint(80, 48);
    public static final WorldPoint STOOL_1 = new WorldPoint(112, 144);
    public static final WorldPoint STOOL_2 = new WorldPoint(48, 112);

    private WorldFixtures() {}

    public static List<FloorMap> floors() {
        return List.of(floor(FLOOR_1, 1, "hall-1f", 0), floor(FLOOR_2, 2, "floor-template", 4));
    }

    private static FloorMap floor(FloorId id, int number, String mapId, int slots) {
        return new FloorMap(
                new FloorInfo(id, number, mapId),
                10,
                8,
                32,
                List.of(new Area(160, 0, 32, 224), new Area(96, 128, 32, 32)),
                List.of(SPAWN_A, SPAWN_B),
                List.of(
                        new Seat("stool-1", STOOL_1, Facing.UP, "bar"),
                        new Seat("stool-2", STOOL_2, Facing.LEFT, null)),
                List.of(new Door("door-1", "studio:1")),
                List.of(new Area(0, 192, 64, 64)),
                slots);
    }

    public static ParticipantId user(int n) {
        return new ParticipantId(String.format("00000000-0000-7000-8000-%012d", n));
    }

    public static ConnectionId conn(String name) {
        return new ConnectionId(name);
    }

    public static Profile profile(String name) {
        return new Profile(name, "0001", new Appearance("skin-1", "hair-1", "color-1", "outfit-1", "none"));
    }
}
