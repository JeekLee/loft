package com.jeeklee.loft.world.domain.model.floor;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.world.domain.model.studio.StudioSlot;
import java.util.List;

/** One floor in the elevator list: its people count and studio slots in door order. */
@CheckReturnValue
public record FloorSummary(FloorInfo floor, int online, List<StudioSlot> slots) {

    public FloorSummary {
        slots = List.copyOf(slots);
    }
}
