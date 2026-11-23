package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** Static description of a floor: id, number shown to people and the map the client loads. */
@CheckReturnValue
public record FloorInfo(FloorId id, int number, String mapId) {}
