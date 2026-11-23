package com.jeeklee.loft.social.domain.model.common;

import java.util.UUID;

public record UserId(UUID value) {
    public UserId {
        java.util.Objects.requireNonNull(value);
    }

    public static UserId of(String value) {
        return new UserId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
