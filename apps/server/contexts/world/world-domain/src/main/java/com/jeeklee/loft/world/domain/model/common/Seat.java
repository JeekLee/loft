package com.jeeklee.loft.world.domain.model.common;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * A map {@code seat} object (R6): the point an avatar sits at (feet), the direction it faces while seated and an
 * optional group (e.g. a table). The seat cell may be a collision cell.
 */
@CheckReturnValue
public record Seat(
        @NonNull String id,
        @NonNull WorldPoint point,
        @NonNull Facing facing,
        @Nullable String group) {

    public Seat {
        if (id.isBlank()) {
            throw new IllegalArgumentException("Seat id must not be blank");
        }
    }
}
