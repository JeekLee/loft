package com.jeeklee.loft.notification.application.repository;

import com.jeeklee.loft.notification.domain.model.Notification;
import java.time.Instant;
import java.util.*;

public interface NotificationRepository {
    boolean insertIfAbsent(Notification item);

    void markRead(UUID recipient, Collection<String> ids, Instant now);

    void deleteInbox(UUID recipient);

    int purgeBefore(Instant cutoff, int limit);
}
