package com.jeeklee.loft.notification.application.port;

import java.util.Set;
import java.util.UUID;

/** Notification's view of social relationships (M22 R17b): a public social query, never social tables. */
public interface NotificationFriends {
    Set<UUID> friendsOf(UUID user);

    boolean blockedEitherWay(UUID a, UUID b);

    java.util.Optional<java.time.Instant> friendshipStartedAt(UUID a, UUID b);
}
