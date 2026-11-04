package com.jeeklee.loft.world.application.port;

import com.jeeklee.loft.world.domain.model.FloorMap;

/**
 * The world's maps (M4): floor 1 is the {@code hall}; every floor from 2 up is an instance of {@code floorTemplate}
 * (the actor relabels it with the floor's id and number); every studio room is an instance of {@code studio}.
 */
public record WorldMaps(FloorMap hall, FloorMap floorTemplate, FloorMap studio) {}
