package com.jeeklee.loft.world.application.support;

import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.ParticipantId;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import com.jeeklee.loft.world.domain.model.presence.Appearance;
import com.jeeklee.loft.world.domain.model.presence.ConnectionId;
import com.jeeklee.loft.world.domain.model.presence.Profile;
import com.jeeklee.loft.world.domain.model.studio.StudioEntry;
import com.jeeklee.loft.world.domain.model.studio.StudioInfo;
import com.jeeklee.loft.world.domain.model.studio.StudioKind;
import java.util.ArrayList;
import java.util.List;

/**
 * Test floors: 10 x 8 tiles of 32 px (320 x 256 px). Collision rects: a wall over column 5 except the bottom row and a
 * block over cell (3, 4) holding seat {@code stool-1} at (112, 144); seat {@code stool-2} at (48, 112) is on a walkable
 * cell. The elevator area is cells (0..1, 6..7). Spawns (48, 48) and (80, 48). Doors sit in row 2: on the hall
 * {@code public-studio:1} over cell (0, 2) and {@code public-studio:2} over (1, 2); on the floor template
 * {@code studio:1..4} over cells (0..3, 2) with slots 1-4. Both spawns and stool-2 are within door reach (48 px);
 * (48, 176) is not.
 *
 * <p>The studio map ({@link #STUDIO}) is the same size without walls: exit door over cell (0, 0), spawns (48, 48) and
 * (80, 48), a booth over cells (5..6, 3..4), no elevator.
 */
public final class WorldFixtures {

    public static final FloorId FLOOR_1 = new FloorId("1");
    public static final FloorId FLOOR_2 = new FloorId("2");
    public static final WorldPoint SPAWN_A = new WorldPoint(48, 48);
    public static final WorldPoint SPAWN_B = new WorldPoint(80, 48);
    public static final WorldPoint STOOL_1 = new WorldPoint(112, 144);
    public static final WorldPoint STOOL_2 = new WorldPoint(48, 112);
    /** A walkable point out of reach of every door and of the studio exit. */
    public static final WorldPoint FAR = new WorldPoint(48, 176);
    /** The centre cell of door slot {@code n} (studio:n / public-studio:n): where people come out. */
    public static WorldPoint doorCell(int slot) {
        return new WorldPoint((slot - 1) * 32 + 16, 80);
    }

    public static final Area BOOTH = new Area(160, 96, 64, 64);

    private WorldFixtures() {}

    public static WorldMaps maps() {
        return new WorldMaps(floor(FLOOR_1, 1, "hall-1f", 0), floor(FLOOR_2, 2, "floor-template", 4), studio());
    }

    /** Floors 1 and 2 as the actor starts them in tests (floor 2 from the template). */
    public static List<FloorMap> floors() {
        return List.of(floor(FLOOR_1, 1, "hall-1f", 0), floor(FLOOR_2, 2, "floor-template", 4));
    }

    private static FloorMap floor(FloorId id, int number, String mapId, int slots) {
        List<Door> doors = new ArrayList<>();
        if (slots == 0) {
            doors.add(new Door("pd1", "public-studio:1", new Area(0, 64, 32, 32), null));
            doors.add(new Door("pd2", "public-studio:2", new Area(32, 64, 32, 32), null));
        } else {
            for (int n = 1; n <= slots; n++) {
                doors.add(new Door("d" + n, "studio:" + n, new Area((n - 1) * 32, 64, 32, 32), n));
            }
        }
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
                doors,
                List.of(new Area(0, 192, 64, 64)),
                slots);
    }

    private static FloorMap studio() {
        return new FloorMap(
                new FloorInfo(new FloorId("studio"), 0, "studio"),
                10,
                8,
                32,
                List.of(),
                List.of(SPAWN_A, SPAWN_B),
                List.of(new Seat("sofa-1", new WorldPoint(48, 208), Facing.DOWN, "sofa")),
                List.of(new Door("exit", "exit", new Area(0, 0, 32, 32), null)),
                List.of(),
                0,
                List.of(BOOTH));
    }

    /** An open studio allocated to {@code owner} on floor {@code floor}, slot {@code slot}. */
    public static StudioEntry studio(String id, int floor, int slot, ParticipantId owner) {
        return new StudioEntry(
                new StudioInfo(
                        id,
                        "studio " + id,
                        owner,
                        false,
                        new FloorId(Integer.toString(floor)),
                        slot,
                        StudioKind.ALLOCATED),
                0);
    }

    /** The same studio locked at {@code lockVersion}. */
    public static StudioEntry locked(StudioEntry entry, long lockVersion) {
        StudioInfo i = entry.info();
        return new StudioEntry(
                new StudioInfo(i.studioId(), i.name(), i.owner(), true, i.floor(), i.slot(), i.kind()), lockVersion);
    }

    public static StudioEntry publicStudio(int n) {
        return new StudioEntry(
                new StudioInfo("public-" + n, "공개 작업실 " + n, null, false, FLOOR_1, n, StudioKind.PUBLIC), 0);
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
