package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** The owner renamed a studio (only when the name changed). Consume AFTER_COMMIT. */
public record StudioRenamed(StudioId studioId, FloorSlot location, StudioName previousName, StudioName name) {
    public String studioIdValue() {
        return studioId.value();
    }
}
