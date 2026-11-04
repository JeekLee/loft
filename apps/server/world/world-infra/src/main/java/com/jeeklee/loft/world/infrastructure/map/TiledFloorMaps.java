package com.jeeklee.loft.world.infrastructure.map;

import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.application.port.WorldMaps;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import com.jeeklee.loft.world.domain.model.FloorMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import org.springframework.stereotype.Component;

/**
 * The world's maps from the Tiled maps on the classpath ({@code maps/<mapId>.tmj}, copied from the repository's
 * {@code maps/} at build time, R8): the hall (floor 1), the floor template (floors 2 and up, M4: the actor relabels it
 * per floor) and the studio interior.
 */
@Component
public class TiledFloorMaps implements FloorMaps {

    /** R2: floor "1" is the LP bar hall. */
    static final FloorInfo HALL = new FloorInfo(new FloorId("1"), 1, "hall-1f");

    /**
     * The allocation floor template. No floor of its own (M4 S5): the actor relabels it for every floor of the studio
     * directory, floor 2 included (the migration seeds it, R2).
     */
    static final FloorInfo FLOOR_TEMPLATE = new FloorInfo(new FloorId("floor-template"), 0, "floor-template");

    /** The studio interior; the actor relabels it with the studio's floor. */
    static final FloorInfo STUDIO = new FloorInfo(new FloorId("studio"), 0, "studio");

    @Override
    public WorldMaps load() {
        return new WorldMaps(load(HALL), load(FLOOR_TEMPLATE), load(STUDIO));
    }

    private static FloorMap load(FloorInfo floor) {
        String resource = "maps/" + floor.mapId() + ".tmj";
        try (InputStream in = TiledFloorMaps.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Map " + resource + " is not on the classpath");
            }
            return TiledMapReader.read(floor, in);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
