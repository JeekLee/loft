package com.jeeklee.loft.notification.domain.model;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

public sealed interface NotificationPayload {
    record Studio(
            String studioName,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String reason) implements NotificationPayload {
        public Studio {
            Objects.requireNonNull(studioName);
            if ((floor == null) != (slot == null)) throw new IllegalArgumentException("location must be paired");
        }
    }

    record FriendRequest(FriendRequestState state) implements NotificationPayload {
        public FriendRequest {
            Objects.requireNonNull(state);
        }
    }

    record FriendAccepted() implements NotificationPayload {}
}
