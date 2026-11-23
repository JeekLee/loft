package com.jeeklee.loft.studio.domain.model.event;

import java.util.*;

public record StudioEventId(String value) {
    public StudioEventId {
        Objects.requireNonNull(value);
        var uuid = UUID.fromString(value);
        if (!uuid.toString().equals(value) || uuid.version() != 7)
            throw new IllegalArgumentException("canonical UUIDv7 required");
    }

    @Override
    public String toString() {
        return value;
    }
}
