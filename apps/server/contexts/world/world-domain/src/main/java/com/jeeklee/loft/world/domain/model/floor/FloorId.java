package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/** Identity of a floor in the world (e.g. {@code "1"}); the value of {@code Scope.floor_id} on the wire. */
@CheckReturnValue
public record FloorId(@NonNull String value) {

    public FloorId {
        if (value.isBlank()) {
            throw new IllegalArgumentException("FloorId must not be blank");
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
