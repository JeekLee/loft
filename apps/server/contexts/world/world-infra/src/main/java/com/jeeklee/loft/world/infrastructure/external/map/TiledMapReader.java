package com.jeeklee.loft.world.infrastructure.external.map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.world.domain.model.common.Facing;
import com.jeeklee.loft.world.domain.model.common.Seat;
import com.jeeklee.loft.world.domain.model.common.WorldPoint;
import com.jeeklee.loft.world.domain.model.floor.Area;
import com.jeeklee.loft.world.domain.model.floor.Door;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Reads one Tiled map ({@code .tmj}, the art track's format, packages/art/README.md "Map conventions") into the
 * world's {@link FloorMap}. Only the object layers the server needs are read, each by its layer name (= object type):
 *
 * <ul>
 *   <li>{@code collision}: rectangles in map pixels, half-open (the walk model, R22). Never tile flags or GIDs.
 *   <li>{@code spawn}: the centre of every walkable cell the object covers (a rectangle covers the cells whose centre it
 *       contains, a point the cell it lies in; packages/art/README.md "Object semantics").
 *   <li>{@code seat}: a point (or a rectangle of at most one tile: its centre); id = the Tiled object id as a decimal
 *       string (R25), required {@code facing} {@code up|down|left|right}, optional {@code group}.
 *   <li>{@code door}: id = object id, required {@code target}; studio doors carry {@code slot} 1–4 (each once), and
 *       the number of slotted doors is the floor's studio slot count.
 *   <li>{@code elevator}: rectangles.
 *   <li>{@code booth}: rectangles, closed to walking until M6 (not part of the walk model's blocked cells).
 * </ul>
 *
 * Tile layers and tile objects ({@code props}) are not read: the server needs no tileset, so it never touches the
 * maps' GIDs. A malformed map throws {@link IllegalStateException} naming the object; the server must not start on it.
 */
public final class TiledMapReader {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_STUDIO_SLOT = 4;

    private TiledMapReader() {}

    /** One {@code door} object as placed: its trigger rectangle and, on the floor template, its studio slot. */
    public record TiledDoor(
            String id, String target, @Nullable Integer slot, Area area) {}

    /** The floor plus what the domain model leaves out (door rectangles and slots). */
    public record TiledFloor(FloorMap map, List<TiledDoor> doors) {}

    public static FloorMap read(FloorInfo info, InputStream tmj) {
        return readFloor(info, tmj).map();
    }

    public static TiledFloor readFloor(FloorInfo info, InputStream tmj) {
        JsonNode root;
        try {
            root = JSON.readTree(tmj);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not parse map " + info.mapId(), e);
        }
        return new Reader(info, root).read();
    }

    private static final class Reader {
        private final FloorInfo info;
        private final JsonNode root;
        private final int tile;
        private final List<Area> collisions = new ArrayList<>();
        private final List<JsonNode> spawnObjects = new ArrayList<>();
        private final List<Seat> seats = new ArrayList<>();
        private final List<TiledDoor> doors = new ArrayList<>();
        private final Set<Integer> slots = new HashSet<>();
        private final List<Area> elevators = new ArrayList<>();
        private final List<Area> booths = new ArrayList<>();

        Reader(FloorInfo info, JsonNode root) {
            this.info = info;
            this.root = root;
            this.tile = root.path("tilewidth").asInt();
        }

        TiledFloor read() {
            if (!"orthogonal".equals(root.path("orientation").asText())) {
                throw malformed("the map must be orthogonal");
            }
            if (tile <= 0 || root.path("tileheight").asInt() != tile) {
                throw malformed("tiles must be square");
            }
            for (JsonNode layer : root.path("layers")) {
                if (!"objectgroup".equals(layer.path("type").asText())) {
                    continue;
                }
                String name = layer.path("name").asText();
                for (JsonNode object : layer.path("objects")) {
                    if (object.has("gid")) {
                        continue; // tile objects are drawing only
                    }
                    switch (name) {
                        case "collision" -> collisions.add(rect(object, "collision"));
                        case "spawn" -> spawnObjects.add(object);
                        case "seat" -> seats.add(seat(object));
                        case "door" -> doors.add(door(object));
                        case "elevator" -> elevators.add(rect(object, "elevator"));
                        case "booth" -> booths.add(rect(object, "booth"));
                        default -> {
                            // board, nowPlaying, light, floorLabel, nameplate: client-side only
                        }
                    }
                }
            }
            int columns = root.path("width").asInt();
            int rows = root.path("height").asInt();
            // The walk model needs the collisions first: spawn rects keep only walkable cells.
            FloorMap withoutSpawns = new FloorMap(
                    info,
                    columns,
                    rows,
                    tile,
                    collisions,
                    List.of(new WorldPoint(0, 0)),
                    List.of(),
                    List.of(),
                    List.of(),
                    0);
            List<WorldPoint> spawns = new ArrayList<>();
            for (JsonNode object : spawnObjects) {
                spawns.addAll(spawnPoints(object, withoutSpawns));
            }
            if (spawns.isEmpty()) {
                throw malformed("no walkable spawn");
            }
            List<Door> plainDoors = doors.stream()
                    .map(d -> new Door(d.id(), d.target(), d.area(), d.slot()))
                    .toList();
            return new TiledFloor(
                    new FloorMap(
                            info,
                            columns,
                            rows,
                            tile,
                            collisions,
                            spawns,
                            seats,
                            plainDoors,
                            elevators,
                            slots.size(),
                            booths),
                    List.copyOf(doors));
        }

        private List<WorldPoint> spawnPoints(JsonNode object, FloorMap walk) {
            if (isPoint(object)) {
                WorldPoint centre = walk.centreOf(walk.cellOf(point(object, "spawn")));
                return walk.contains(centre) && !walk.isBlocked(centre) ? List.of(centre) : List.of();
            }
            Area area = rect(object, "spawn");
            List<WorldPoint> points = new ArrayList<>();
            for (int y = area.y() / tile * tile + tile / 2; y < area.y() + area.height(); y += tile) {
                for (int x = area.x() / tile * tile + tile / 2; x < area.x() + area.width(); x += tile) {
                    WorldPoint centre = new WorldPoint(x, y);
                    if (area.contains(centre) && walk.contains(centre) && !walk.isBlocked(centre)) {
                        points.add(centre);
                    }
                }
            }
            return points;
        }

        private Seat seat(JsonNode object) {
            String id = id(object);
            WorldPoint point;
            if (isPoint(object)) {
                point = point(object, "seat");
            } else {
                Area area = rect(object, "seat");
                if (area.width() > tile || area.height() > tile) {
                    throw malformed("seat " + id + " is larger than one tile");
                }
                point = new WorldPoint(area.x() + area.width() / 2, area.y() + area.height() / 2);
            }
            String facing = property(object, "facing");
            if (facing == null) {
                throw malformed("seat " + id + " has no facing");
            }
            return new Seat(id, point, facing(facing, "seat " + id), property(object, "group"));
        }

        private TiledDoor door(JsonNode object) {
            String id = id(object);
            String target = property(object, "target");
            if (target == null || target.isBlank()) {
                throw malformed("door " + id + " has no target");
            }
            Area area = rect(object, "door");
            JsonNode slot = propertyNode(object, "slot");
            Integer slotNumber = null;
            if (slot != null) {
                int number = slot.asInt();
                if (!slot.isIntegralNumber() || number < 1 || number > MAX_STUDIO_SLOT) {
                    throw malformed("door " + id + " has slot " + slot + ", expected 1-" + MAX_STUDIO_SLOT);
                }
                if (!slots.add(number)) {
                    throw malformed("door " + id + " repeats slot " + number);
                }
                slotNumber = number;
            }
            return new TiledDoor(id, target, slotNumber, area);
        }

        private Area rect(JsonNode object, String kind) {
            String what = kind + " " + id(object);
            int width = integral(object, "width", what);
            int height = integral(object, "height", what);
            if (width <= 0 || height <= 0) {
                throw malformed(what + " must be a rectangle with a positive size");
            }
            return new Area(integral(object, "x", what), integral(object, "y", what), width, height);
        }

        private WorldPoint point(JsonNode object, String kind) {
            String what = kind + " " + id(object);
            return new WorldPoint(integral(object, "x", what), integral(object, "y", what));
        }

        private int integral(JsonNode object, String field, String what) {
            double value = object.path(field).asDouble(Double.NaN);
            if (Double.isNaN(value) || value != Math.rint(value)) {
                throw malformed(what + " has a non-integral " + field + " (" + object.path(field) + ")");
            }
            return (int) value;
        }

        private static boolean isPoint(JsonNode object) {
            return object.path("point").asBoolean(false);
        }

        private String id(JsonNode object) {
            JsonNode id = object.get("id");
            if (id == null || !id.isIntegralNumber()) {
                throw malformed("an object without an integer id");
            }
            return Long.toString(id.asLong());
        }

        private Facing facing(String value, String what) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "up" -> Facing.UP;
                case "down" -> Facing.DOWN;
                case "left" -> Facing.LEFT;
                case "right" -> Facing.RIGHT;
                default -> throw malformed(what + " has facing '" + value + "', expected up|down|left|right");
            };
        }

        private static @Nullable String property(JsonNode object, String name) {
            JsonNode value = propertyNode(object, name);
            return value == null || value.asText().isEmpty() ? null : value.asText();
        }

        private static @Nullable JsonNode propertyNode(JsonNode object, String name) {
            for (JsonNode property : object.path("properties")) {
                if (name.equals(property.path("name").asText())) {
                    return property.get("value");
                }
            }
            return null;
        }

        private IllegalStateException malformed(String problem) {
            return new IllegalStateException("Map " + info.mapId() + ": " + problem);
        }
    }
}
