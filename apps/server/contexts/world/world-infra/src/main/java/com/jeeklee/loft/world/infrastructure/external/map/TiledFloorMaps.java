package com.jeeklee.loft.world.infrastructure.external.map;

import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.domain.model.floor.FloorId;
import com.jeeklee.loft.world.domain.model.floor.FloorInfo;
import com.jeeklee.loft.world.domain.model.floor.FloorMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * The world's maps from the Tiled maps on the classpath ({@code maps/<mapId>.tmj}, copied from the repository's
 * {@code maps/} at build time, R8): the hall (floor 1), the floor template (floors 2 and up, M4: the actor relabels it
 * per floor) and all five studio interiors.
 */
@Component
public class TiledFloorMaps implements FloorMaps {
    private final ClassLoader resources;

    public TiledFloorMaps() {
        this(TiledFloorMaps.class.getClassLoader());
    }

    TiledFloorMaps(ClassLoader resources) {
        this.resources = resources;
    }

    /** R2: floor "1" is the LP bar hall. */
    static final FloorInfo HALL = new FloorInfo(new FloorId("1"), 1, "hall-1f");

    /**
     * The allocation floor template. No floor of its own (M4 S5): the actor relabels it for every floor of the studio
     * directory, floor 2 included (the migration seeds it, R2).
     */
    static final FloorInfo FLOOR_TEMPLATE = new FloorInfo(new FloorId("floor-template"), 0, "floor-template");

    @Override
    public WorldMaps load() {
        Map<String, FloorMap> studios = new HashMap<>();
        WorldMaps.STUDIO_MAP_IDS.forEach(
                (design, mapId) -> studios.put(design, load(new FloorInfo(new FloorId(mapId), 0, mapId))));
        return new WorldMaps(load(HALL), load(FLOOR_TEMPLATE), Objects.requireNonNull(studios.get("default")), studios);
    }

    private FloorMap load(FloorInfo floor) {
        String resource = "maps/" + floor.mapId() + ".tmj";
        try (InputStream in = resources.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Map " + resource + " is not on the classpath");
            }
            return TiledMapReader.read(floor, in);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
