package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.model.common.StudioId;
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
