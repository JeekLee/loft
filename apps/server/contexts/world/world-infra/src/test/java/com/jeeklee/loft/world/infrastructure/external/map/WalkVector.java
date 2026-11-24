package com.jeeklee.loft.world.infrastructure.external.map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Cell;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * One art-track conformance vector ({@code maps/conformance/<map>.walk.json}, format {@code loft-walk-v2},
 * packages/art/README.md): what a loader must derive from the map. This is the only place that knows the vector
 * format; a format change touches {@link #read} only.
 *
 * @param map the map file name, e.g. {@code hall-1f.tmj}
 * @param collision the collision rects as read from the map ({@code [x0, y0, x1, y1]} in the file)
 * @param blockedSteps steps between two walkable cells, each once toward the right or lower neighbour
 * @param doorCells per door object, in object order
 * @param spawnCells every cell of every spawn, sorted
 * @param seatCells per seat object, in object order
 */
record WalkVector(
        String map,
        int width,
        int height,
        int tile,
        List<Area> collision,
        Set<Cell> blockedCells,
        Set<List<Cell>> blockedSteps,
        List<DoorCells> doorCells,
        List<Cell> spawnCells,
        List<SeatCell> seatCells) {

    static final String MODEL = "loft-walk-v2";

    record DoorCells(String target, @Nullable Integer slot, Set<Cell> cells) {}

    record SeatCell(
            Cell cell,
            WorldPoint point,
            String facing,
            @Nullable String group) {}

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The map's id: its file name without {@code .tmj}. */
    String mapId() {
        return map.replaceFirst("\\.tmj$", "");
    }

    static Stream<WalkVector> all() throws IOException {
        Path dir = Path.of(System.getProperty("loft.walkVectors", "../../../../maps/conformance"));
        List<WalkVector> vectors = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".walk.json"))
                    .sorted()
                    .toList()) {
                vectors.add(read(file));
            }
        }
        if (vectors.isEmpty()) {
            throw new IllegalStateException("No conformance vectors in " + dir.toAbsolutePath());
        }
        return vectors.stream();
    }

    static WalkVector read(Path file) throws IOException {
        JsonNode root = JSON.readTree(file.toFile());
        if (!MODEL.equals(root.path("model").asText())) {
            throw new IllegalStateException(file + " is " + root.path("model") + ", this reader knows " + MODEL);
        }
        List<Area> rects = new ArrayList<>();
        for (JsonNode r : root.path("collision")) { // [x0, y0, x1, y1]
            rects.add(new Area(
                    r.get(0).asInt(),
                    r.get(1).asInt(),
                    r.get(2).asInt() - r.get(0).asInt(),
                    r.get(3).asInt() - r.get(1).asInt()));
        }
        Set<Cell> cells = new LinkedHashSet<>();
        for (JsonNode c : root.path("blockedCells")) {
            cells.add(new Cell(c.get(0).asInt(), c.get(1).asInt()));
        }
        Set<List<Cell>> steps = new LinkedHashSet<>();
        for (JsonNode s : root.path("blockedSteps")) { // [[x, y], [x2, y2]]
            steps.add(List.of(
                    new Cell(s.get(0).get(0).asInt(), s.get(0).get(1).asInt()),
                    new Cell(s.get(1).get(0).asInt(), s.get(1).get(1).asInt())));
        }
        List<DoorCells> doors = new ArrayList<>();
        for (JsonNode d : root.path("doorCells")) {
            doors.add(new DoorCells(
                    d.path("target").asText(),
                    d.has("slot") ? d.get("slot").asInt() : null,
                    new LinkedHashSet<>(cells(d.path("cells")))));
        }
        List<SeatCell> seats = new ArrayList<>();
        for (JsonNode seat : root.path("seatCells")) {
            seats.add(new SeatCell(
                    cell(seat.path("cell")),
                    new WorldPoint(
                            seat.path("point").get(0).asInt(),
                            seat.path("point").get(1).asInt()),
                    seat.path("facing").asText(),
                    seat.has("group") ? seat.get("group").asText() : null));
        }
        return new WalkVector(
                root.path("map").asText(),
                root.path("width").asInt(),
                root.path("height").asInt(),
                root.path("tile").asInt(),
                rects,
                cells,
                steps,
                doors,
                cells(root.path("spawnCells")),
                seats);
    }

    private static Cell cell(JsonNode xy) {
        return new Cell(xy.get(0).asInt(), xy.get(1).asInt());
    }

    private static List<Cell> cells(JsonNode list) {
        List<Cell> out = new ArrayList<>();
        list.forEach(xy -> out.add(cell(xy)));
        return out;
    }

    @Override
    public String toString() {
        return map;
    }
}
