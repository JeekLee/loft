package com.jeeklee.loft.gathering.domain.model.gathering;

import com.jeeklee.loft.gathering.domain.model.common.StudioId;

import java.util.Objects;

public record StudioVenue(StudioId studioId) implements Venue {
    public StudioVenue {
        Objects.requireNonNull(studioId);
    }

    public StudioVenue(String id) {
        this(new StudioId(id));
    }

    @Override
    public String key() {
        return studioId.value();
    }
}
