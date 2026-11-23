package com.jeeklee.loft.notification.domain.model.notification;

import java.util.Objects;
import java.util.UUID;

public record NotificationId(String value) {
    public NotificationId {
        Objects.requireNonNull(value);
        if (!UUID.fromString(value).toString().equals(value))
            throw new IllegalArgumentException("canonical notification UUID required");
    }
}
