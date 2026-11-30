package com.jeeklee.loft.social.api.internal;

import java.util.Set;
import java.util.UUID;

/** Current friendship and block queries used by notification alert policy. */
public interface NotificationSocial {
    Set<UUID> friendsOf(UUID user);

    boolean blockedEitherWay(UUID a, UUID b);

    java.util.Optional<java.time.Instant> friendshipStartedAt(UUID a, UUID b);
}
