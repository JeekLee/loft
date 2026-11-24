package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.application.dto.WorldMaps;

/**
 * The world's maps as plain {@link com.jeeklee.loft.world.domain.model.floor.FloorMap}s: the hall (floor 1), the floor
 * template (floors 2 and up, which come from the studio directory) and the studio interior. Read once when the world
 * actor is built; the implementation parses the Tiled maps ({@code world-infra}).
 */
public interface FloorMaps {

    /** The maps; fails when a map is missing or malformed (the server must not start without it). */
    WorldMaps load();
}
