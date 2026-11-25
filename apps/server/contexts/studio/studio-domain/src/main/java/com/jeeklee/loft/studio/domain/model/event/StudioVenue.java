package com.jeeklee.loft.studio.domain.model.event;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import lombok.NonNull;

public record StudioVenue(@NonNull StudioId studioId) {

    public StudioVenue(String id) {
        this(new StudioId(id));
    }

    public String key() {
        return studioId.value();
    }
}
