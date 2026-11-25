package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** Re-read committed directory state through StudioEventRelay. */
public record StudioAnnouncementsChanged(StudioId studioId) {
    public String studioIdValue() {
        return studioId.value();
    }
}
