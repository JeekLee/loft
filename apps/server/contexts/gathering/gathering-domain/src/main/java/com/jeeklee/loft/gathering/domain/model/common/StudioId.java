package com.jeeklee.loft.gathering.domain.model.common;

import java.util.Objects;

/** Gathering's reference to a recorded studio, including a closed allocation. */
public record StudioId(String value) {
    public StudioId {
        Objects.requireNonNull(value);
        if (value.isBlank() || value.equals("hall")) throw new IllegalArgumentException("studio id required");
    }
}
