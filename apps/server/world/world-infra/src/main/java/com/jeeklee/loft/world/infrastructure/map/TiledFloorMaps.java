package com.jeeklee.loft.world.infrastructure.map;

import com.jeeklee.loft.world.application.port.FloorMaps;
import com.jeeklee.loft.world.domain.model.FloorId;
import com.jeeklee.loft.world.domain.model.FloorInfo;
import com.jeeklee.loft.world.domain.model.FloorMap;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * The world's floors from the Tiled maps on the classpath ({@code maps/<mapId>.tmj}, copied from the repository's
 * {@code maps/} at build time, R8). The floor list is static (R2) until floors are created at runtime (M4).
 */
@Component
public class TiledFloorMaps implements FloorMaps {

    /** R2: floor "1" is the LP bar hall, floor "2" the development/test floor template (in production too). */
    static final List<FloorInfo> FLOORS = List.of(
            new FloorInfo(new FloorId("1"), 1, "hall-1f"), new FloorInfo(new FloorId("2"), 2, "floor-template"));

    @Override
    public List<FloorMap> load() {
        return FLOORS.stream().map(TiledFloorMaps::load).toList();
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
