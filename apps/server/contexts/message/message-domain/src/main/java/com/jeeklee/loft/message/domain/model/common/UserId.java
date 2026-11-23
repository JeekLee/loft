package com.jeeklee.loft.message.domain.model.common;

import java.util.Objects;
import java.util.UUID;

/** The message BC's reference to an identity user (no cross-BC aggregate reference). */
public record UserId(UUID value) {
    public UserId {
        Objects.requireNonNull(value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
