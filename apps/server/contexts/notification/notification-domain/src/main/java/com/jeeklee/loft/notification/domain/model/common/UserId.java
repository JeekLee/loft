package com.jeeklee.loft.notification.domain.model.common;

import com.jeeklee.loft.notification.domain.model.notification.Notification;

import java.util.Objects;
import java.util.UUID;

/** Notification's reference to an identity user, without a cross-BC aggregate reference. */
public record UserId(UUID value) {
    public UserId {
        Objects.requireNonNull(value);
    }
}
