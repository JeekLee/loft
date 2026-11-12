package com.jeeklee.loft.notification.application.repository;

import com.jeeklee.loft.notification.domain.model.Notification;
import java.time.Instant;
import java.util.*;

public interface NotificationRepository {
    boolean insertIfAbsent(Notification item);

    /** Atomically marks unread owned rows and returns only IDs changed by this request. */
    List<String> markRead(UUID recipient, Collection<String> ids, Instant now);

    void deleteInbox(UUID recipient);

    int purgeBefore(Instant cutoff, int limit);
}
