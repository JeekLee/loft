package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.FloorMap;
import java.util.List;

/**
 * The world's floors as plain {@link FloorMap}s (R2: floor "1" = the hall, floor "2" = the floor template). Read once
 * when the world actor is built; the implementation parses the Tiled maps ({@code world-infra}).
 */
public interface FloorMaps {

    /** Every floor of the world; fails when a map is missing or malformed (the server must not start without it). */
    List<FloorMap> load();
}
