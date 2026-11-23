package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public interface FriendPresence {
    Map<UserId, Presence> locate(Set<UserId> friends);

    enum Status {
        ONLINE,
        AWAY,
        OFFLINE
    }

    record Floor(String id, int number) {}

    /** The friend performs on the live stage of the allocated studio at floor {@code floor}, slot {@code slot}. */
    record Performing(int floor, int slot) {}

    record Presence(
            Status status,
            @Nullable Floor floor,
            @Nullable String roomStudioId,
            @Nullable Performing performing) {
        public Presence(Status status, @Nullable Floor floor, @Nullable String roomStudioId) {
            this(status, floor, roomStudioId, null);
        }

        public static Presence offline() {
            return new Presence(Status.OFFLINE, null, null, null);
        }
    }
}
