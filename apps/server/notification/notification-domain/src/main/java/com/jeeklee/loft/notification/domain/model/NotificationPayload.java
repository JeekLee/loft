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

    /**
     * A friend's perform in their allocated studio (M22 R17): where it is, which queue item it follows and whether it
     * is still live. A re-point (R18) replaces the whole payload; an end only clears {@code live}.
     */
    record Perform(String studioId, int floor, int slot, String itemId, boolean live) implements NotificationPayload {
        public Perform {
            Objects.requireNonNull(studioId);
            Objects.requireNonNull(itemId);
            if (floor < 1 || slot < 1) throw new IllegalArgumentException("perform needs a studio floor and slot");
        }

        public Perform ended() {
            return new Perform(studioId, floor, slot, itemId, false);
        }
    }
}
