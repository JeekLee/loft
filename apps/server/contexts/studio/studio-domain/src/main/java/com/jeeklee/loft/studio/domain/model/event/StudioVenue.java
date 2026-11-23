package com.jeeklee.loft.studio.domain.model.event;

import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import java.util.Objects;

public record StudioVenue(StudioId studioId) {
    public StudioVenue {
        Objects.requireNonNull(studioId);
    }

    public StudioVenue(String id) {
        this(new StudioId(id));
    }

    public String key() {
        return studioId.value();
    }
}
