package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/** Static description of a floor: id, number shown to people and the map the client loads. */
@CheckReturnValue
public record FloorInfo(
        @NonNull FloorId id, int number, @NonNull String mapId) {}
