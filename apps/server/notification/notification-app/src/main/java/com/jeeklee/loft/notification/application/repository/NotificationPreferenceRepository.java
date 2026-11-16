package com.jeeklee.loft.notification.application.repository;

import java.time.Instant;
import java.util.UUID;

/** Per-user notification preferences; a missing row means the defaults (friend perform alerts on). */
public interface NotificationPreferenceRepository {
    boolean friendPerform(UUID user);

    void setFriendPerform(UUID user, boolean on, Instant at);

    void delete(UUID user);
}
