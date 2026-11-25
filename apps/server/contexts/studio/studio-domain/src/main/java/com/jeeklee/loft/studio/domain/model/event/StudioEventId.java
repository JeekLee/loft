package com.jeeklee.loft.studio.domain.model.event;

import java.util.*;
import lombok.NonNull;

public record StudioEventId(@NonNull String value) {
    public StudioEventId {
        var uuid = UUID.fromString(value);
        if (!uuid.toString().equals(value) || uuid.version() != 7)
            throw new IllegalArgumentException("canonical UUIDv7 required");
    }

    @Override
    public String toString() {
        return value;
    }
}
