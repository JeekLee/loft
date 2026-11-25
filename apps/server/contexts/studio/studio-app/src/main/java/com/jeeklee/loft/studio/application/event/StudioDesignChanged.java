package com.jeeklee.loft.studio.application.event;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;

/** Consume after commit through the existing studio directory push. */
public record StudioDesignChanged(StudioId studioId) {
    public String studioIdValue() {
        return studioId.value();
    }
}
