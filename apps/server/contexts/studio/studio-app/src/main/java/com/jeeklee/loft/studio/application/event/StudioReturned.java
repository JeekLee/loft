package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** The owner gave the studio back: its slot is free and its lock cleared. Consume AFTER_COMMIT. */
public record StudioReturned(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name) {
    public String studioIdValue() {
        return studioId.value();
    }
}
