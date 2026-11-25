package com.jeeklee.loft.world.domain.model.studio;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import lombok.NonNull;

/**
 * One studio door on a floor as the floor snapshot and the elevator list show it. {@code slot} is the door's slot
 * number (1-4); {@code name} and {@code studioId} are empty while EMPTY; {@code online} counts the people inside,
 * disconnect grace included.
 */
@CheckReturnValue
public record StudioSlot(
        @NonNull StudioSlotState state,
        @NonNull String name,
        int slot,
        @NonNull String studioId,
        int online,
        @NonNull String plateColor,
        @NonNull String intro,
        long photoVersion) {
    public StudioSlot(StudioSlotState state, String name, int slot, String studioId, int online) {
        this(state, name, slot, studioId, online, "", "", 0);
    }

    public static StudioSlot empty(int slot) {
        return new StudioSlot(StudioSlotState.EMPTY, "", slot, "", 0);
    }
}
