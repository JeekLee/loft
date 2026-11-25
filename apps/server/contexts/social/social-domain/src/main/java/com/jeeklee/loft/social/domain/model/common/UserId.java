package com.jeeklee.loft.social.domain.model.common;

import java.util.UUID;
import lombok.NonNull;

public record UserId(@NonNull UUID value) {
    public static UserId of(String value) {
        return new UserId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
