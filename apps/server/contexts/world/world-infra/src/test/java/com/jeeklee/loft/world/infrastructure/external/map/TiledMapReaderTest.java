package com.jeeklee.loft.world.infrastructure.external.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class TiledMapReaderTest {

    static Stream<WalkVector> vectors() throws IOException {
        return WalkVector.all();
    }

    /** The .tmj as packaged on the classpath (copied from the repository's maps/ by processResources). */
    private static TiledMapReader.TiledFloor loadFloor(String mapId) throws IOException {
        try (InputStream in = TiledMapReaderTest.class.getResourceAsStream("/maps/" + mapId + ".tmj")) {
            assertThat(in).as("classpath maps/%s.tmj", mapId).isNotNull();
            return TiledMapReader.readFloor(new FloorInfo(new FloorId("x"), 1, mapId), in);
        }
    }

    private static FloorMap load(String mapId) throws IOException {
        return loadFloor(mapId).map();
    }

    /** Cells a rectangle covers: those whose centre it contains (packages/art/README.md "Object semantics"). */
    private static Set<Cell> cellsOf(Area area, FloorMap map) {
        Set<Cell> cells = new LinkedHashSet<>();
        for (int row = 0; row < map.rows(); row++) {
            for (int column = 0; column < map.columns(); column++) {
                Cell cell = new Cell(column, row);
                if (area.contains(map.centreOf(cell))) {
                    cells.add(cell);
                }
            }
        }
        return cells;
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void derivesExactlyTheConformanceVectorsSpawnDoorAndSeatCells(WalkVector vector) throws IOException {
        TiledMapReader.TiledFloor floor = loadFloor(vector.mapId());
        FloorMap map = floor.map();

        assertThat(map.spawns()).extracting(map::cellOf).containsExactlyElementsOf(vector.spawnCells());
        assertThat(floor.doors())
                .extracting(d -> new WalkVector.DoorCells(d.target(), d.slot(), cellsOf(d.area(), map)))
                .containsExactlyElementsOf(vector.doorCells());
        assertThat(map.seats())
                .extracting(s -> new WalkVector.SeatCell(
                        map.cellOf(s.point()),
                        s.point(),
                        s.facing().name().toLowerCase(java.util.Locale.ROOT),
                        s.group()))
                .containsExactlyElementsOf(vector.seatCells());
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void derivesExactlyTheConformanceVectorsCollisionCellsAndSteps(WalkVector vector) throws IOException {
        FloorMap map = load(vector.mapId());

        assertThat(map.columns()).isEqualTo(vector.width());
        assertThat(map.rows()).isEqualTo(vector.height());
        assertThat(map.tileSize()).isEqualTo(vector.tile());
        assertThat(map.collisions()).containsExactlyInAnyOrderElementsOf(vector.collision());
        assertThat(map.blockedCells()).isEqualTo(vector.blockedCells());
        Set<List<Cell>> steps = new LinkedHashSet<>();
        for (int row = 0; row < map.rows(); row++) {
            for (int column = 0; column < map.columns(); column++) {
                Cell a = new Cell(column, row);
                for (Cell b : List.of(new Cell(column + 1, row), new Cell(column, row + 1))) {
                    if (!map.isBlocked(a) && !map.isBlocked(b) && map.isStepBlocked(a, b)) {
                        steps.add(List.of(a, b));
                    }
                }
            }
        }
        assertThat(steps).isEqualTo(vector.blockedSteps());
    }

    @ParameterizedTest
    @MethodSource("vectors")
    void everySpawnIsAWalkableCellCentreAndEverySeatTouchesAWalkableCell(WalkVector vector) throws IOException {
        FloorMap map = load(vector.mapId());

        assertThat(map.spawns()).isNotEmpty().allSatisfy(spawn -> {
            assertThat(map.isBlocked(spawn)).as("spawn %s blocked", spawn).isFalse();
            assertThat(map.centreOf(map.cellOf(spawn))).isEqualTo(spawn);
        });
        assertThat(map.seats()).allSatisfy(seat -> {
            Cell cell = map.cellOf(seat.point());
            boolean walkableNeighbour = Stream.of(
                            new Cell(cell.column() + 1, cell.row()),
                            new Cell(cell.column() - 1, cell.row()),
                            new Cell(cell.column(), cell.row() + 1),
                            new Cell(cell.column(), cell.row() - 1))
                    .anyMatch(c -> !map.isBlocked(c));
            assertThat(walkableNeighbour)
                    .as("seat %s next to a walkable cell", seat.id())
                    .isTrue();
        });
    }

    @Test
    void readsTheHallsObjects() throws IOException {
        FloorMap hall = load("hall-1f");

        // spawn rect (128,128) 64x32 → the centres of the two cells it covers (M2b: the frame shifted it 32 px right)
        assertThat(hall.spawns()).containsExactly(new WorldPoint(144, 144), new WorldPoint(176, 144));
        assertThat(hall.elevators()).containsExactly(new Area(32, 32, 64, 64));
        assertThat(hall.seats()).extracting(Seat::id).containsExactly("52", "53", "54", "55", "56");
        // seat id = Tiled object id as a decimal string (R25), the point as placed, facing and group from properties
        assertThat(hall.seat("52")).contains(new Seat("52", new WorldPoint(272, 141), Facing.UP, "bar"));
        assertThat(hall.seat("61")).isEmpty();
        for (int row = 5; row <= 6; row++) {
            for (int column = 1; column <= 12; column++) {
                assertThat(hall.isBlocked(new Cell(column, row))).isFalse();
            }
        }
        assertThat(hall.doors())
                .containsExactly(
                        new Door("46", "elevator", new Area(32, 96, 64, 32), null),
                        new Door("47", "public-studio:1", new Area(96, 96, 32, 32), null),
                        new Door("48", "public-studio:2", new Area(128, 96, 32, 32), null));
        assertThat(hall.booths()).isEmpty();
        assertThat(hall.studioSlots()).isZero();
    }

    @Test
    void readsTheFloorTemplatesStudioSlots() throws IOException {
        FloorMap floor = load("floor-template");

        assertThat(floor.studioSlots()).isEqualTo(4);
        assertThat(floor.doors())
                .extracting(Door::target)
                .containsExactly("elevator", "studio:1", "studio:2", "studio:3", "studio:4");
        assertThat(floor.elevators()).containsExactly(new Area(40, 32, 64, 64));
        assertThat(floor.seats()).extracting(Seat::id).containsExactly("31", "32");
        assertThat(floor.door("studio:2")).contains(new Door("27", "studio:2", new Area(224, 96, 32, 32), 2));
    }

    @Test
    void readsTheStudioExitAndBooth() throws IOException {
        FloorMap studio = load("studio");

        assertThat(studio.doors()).extracting(Door::target).containsExactly("exit");
        assertThat(studio.door("exit").orElseThrow().area()).isEqualTo(new Area(192, 64, 32, 32));
        assertThat(studio.booths()).containsExactly(new Area(224, 64, 64, 160));
        assertThat(studio.elevators()).isEmpty();
        assertThat(studio.studioSlots()).isZero();
        // The spawn is within reach (48 px) of the exit: people arrive next to the door they came through.
        assertThat(studio.spawns())
                .allSatisfy(
                        spawn -> assertThat(studio.door("exit").orElseThrow().reaches(spawn, 48))
                                .isTrue());
    }

    // --- malformed maps fail loudly (the server must not start on a broken map)

    private static FloorMap readJson(String objectLayers) {
        String json = """
                {"width": 4, "height": 3, "tilewidth": 32, "tileheight": 32, "orientation": "orthogonal",
                 "layers": [%s]}
                """.formatted(objectLayers);
        return TiledMapReader.read(
                new FloorInfo(new FloorId("t"), 1, "t"),
                new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static final String SPAWN = """
            {"type": "objectgroup", "name": "spawn", "objects": [
              {"id": 1, "type": "spawn", "x": 32, "y": 32, "width": 32, "height": 32}]}""";

    @Test
    void aPointSpawnAndARectSeatAreReadAsPoints() {
        FloorMap map = readJson("""
                {"type": "objectgroup", "name": "spawn", "objects": [
                  {"id": 1, "type": "spawn", "x": 40, "y": 50, "width": 0, "height": 0, "point": true}]},
                {"type": "objectgroup", "name": "seat", "objects": [
                  {"id": 7, "type": "seat", "x": 64, "y": 64, "width": 32, "height": 32,
                   "properties": [{"name": "facing", "type": "string", "value": "right"}]}]}""");

        assertThat(map.spawns()).containsExactly(new WorldPoint(48, 48)); // the centre of the cell it lies in
        assertThat(map.seats()).containsExactly(new Seat("7", new WorldPoint(80, 80), Facing.RIGHT, null));
        assertThat(map.collisions()).isEmpty();
    }

    @Test
    void tileObjectsAndUnknownLayersAreIgnored() {
        FloorMap map = readJson(SPAWN + """
                ,{"type": "objectgroup", "name": "props", "objects": [
                  {"id": 2, "gid": 33, "x": 0, "y": 64, "width": 64, "height": 64}]},
                {"type": "objectgroup", "name": "light", "objects": [
                  {"id": 3, "type": "light", "x": 5, "y": 5, "width": 0, "height": 0, "point": true}]},
                {"type": "tilelayer", "name": "floor", "data": [1, 2, 3]}""");

        assertThat(map.collisions()).isEmpty();
        assertThat(map.doors()).isEmpty();
    }

    @Test
    void rejectsASeatWithoutFacing() {
        assertThatThrownBy(() -> readJson(SPAWN + """
                        ,{"type": "objectgroup", "name": "seat", "objects": [
                          {"id": 9, "type": "seat", "x": 48, "y": 48, "width": 0, "height": 0, "point": true}]}"""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("seat 9")
                .hasMessageContaining("facing");
    }

    @Test
    void rejectsADoorSlotOutsideOneToFourAndADuplicateSlot() {
        assertThatThrownBy(() -> readJson(SPAWN + """
                        ,{"type": "objectgroup", "name": "door", "objects": [
                          {"id": 9, "type": "door", "x": 0, "y": 0, "width": 32, "height": 32, "properties": [
                            {"name": "target", "type": "string", "value": "studio:5"},
                            {"name": "slot", "type": "int", "value": 5}]}]}"""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("slot");
        assertThatThrownBy(() -> readJson(SPAWN + """
                        ,{"type": "objectgroup", "name": "door", "objects": [
                          {"id": 9, "type": "door", "x": 0, "y": 0, "width": 32, "height": 32, "properties": [
                            {"name": "target", "type": "string", "value": "studio:1"}, {"name": "slot", "type": "int", "value": 1}]},
                          {"id": 10, "type": "door", "x": 32, "y": 0, "width": 32, "height": 32, "properties": [
                            {"name": "target", "type": "string", "value": "studio:1"}, {"name": "slot", "type": "int", "value": 1}]}]}"""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("slot");
    }

    @Test
    void rejectsANonIntegralCollisionRectAndANonOrthogonalMap() {
        assertThatThrownBy(() -> readJson(SPAWN + """
                        ,{"type": "objectgroup", "name": "collision", "objects": [
                          {"id": 9, "type": "collision", "x": 0.5, "y": 0, "width": 32, "height": 32}]}"""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("collision 9");
        String iso =
                "{\"width\": 4, \"height\": 3, \"tilewidth\": 32, \"tileheight\": 32, \"orientation\": \"isometric\","
                        + " \"layers\": [" + SPAWN + "]}";
        assertThatThrownBy(() -> TiledMapReader.read(
                        new FloorInfo(new FloorId("t"), 1, "t"),
                        new ByteArrayInputStream(iso.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("orthogonal");
    }
}
