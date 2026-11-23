package com.jeeklee.loft.gathering.domain.model.gathering;

import java.util.*;

public record GatheringId(String value) {
    public GatheringId {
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
