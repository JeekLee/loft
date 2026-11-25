package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.studio.FloorNumber;

/** An approval found every slot taken and added {@code floor} (published before the StudioAllocated on it). Consume AFTER_COMMIT. */
public record FloorAdded(FloorNumber floor) {
    public int floorValue() {
        return floor.value();
    }
}
