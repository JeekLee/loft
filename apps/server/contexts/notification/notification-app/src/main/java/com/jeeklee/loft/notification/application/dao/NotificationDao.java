package com.jeeklee.loft.notification.application.dao;

import com.jeeklee.loft.notification.domain.model.notification.Notification;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;

public interface NotificationDao {
    Optional<Notification> find(UUID recipient, String id);

    List<Notification> page(UUID recipient, Instant cutoff, @Nullable Notification before, int limit);

    List<Notification> findAll(UUID recipient, Collection<String> ids, Instant cutoff);

    List<Notification> unreadStudio(UUID recipient, Instant cutoff, int limit);

    long unreadCount(UUID recipient, Instant cutoff);
}
