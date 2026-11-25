package com.jeeklee.loft.notification.domain.model.notification;

import java.util.UUID;
import lombok.NonNull;

public record NotificationId(@NonNull String value) {
    public NotificationId {
        if (!UUID.fromString(value).toString().equals(value))
            throw new IllegalArgumentException("canonical notification UUID required");
    }
}
