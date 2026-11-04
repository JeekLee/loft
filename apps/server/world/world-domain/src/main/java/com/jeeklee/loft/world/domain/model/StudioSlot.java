package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;

/** One studio door on a floor as the elevator list shows it; {@code name} is empty while EMPTY. */
@CheckReturnValue
public record StudioSlot(StudioSlotState state, String name) {

    public static StudioSlot empty() {
        return new StudioSlot(StudioSlotState.EMPTY, "");
    }
}
