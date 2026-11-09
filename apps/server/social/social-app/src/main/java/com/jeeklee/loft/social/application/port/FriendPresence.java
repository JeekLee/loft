package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.UserId;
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

    record Presence(
            Status status, @Nullable Floor floor, @Nullable String roomStudioId) {
        public static Presence offline() {
            return new Presence(Status.OFFLINE, null, null);
        }
    }
}
