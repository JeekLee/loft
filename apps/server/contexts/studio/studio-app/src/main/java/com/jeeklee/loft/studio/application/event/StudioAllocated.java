package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.common.StudioName;
import com.jeeklee.loft.studio.domain.model.studio.FloorSlot;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** A new studio exists at {@code location}, open (not locked). Consume AFTER_COMMIT. */
public record StudioAllocated(StudioId studioId, MemberId ownerId, FloorSlot location, StudioName name) {
    public String studioIdValue() {
        return studioId.value();
    }
}
