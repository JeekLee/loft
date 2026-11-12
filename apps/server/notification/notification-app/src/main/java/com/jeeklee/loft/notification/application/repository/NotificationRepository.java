package com.jeeklee.loft.notification.application.repository;

import com.jeeklee.loft.notification.domain.model.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.Notification;
import java.time.Instant;
import java.util.*;

public interface NotificationRepository {
    boolean insertIfAbsent(Notification item);

    /** Closes only a matching PENDING received item; returns its ID only when changed. */
    Optional<String> closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state);

    /** Atomically marks unread owned rows and returns only IDs changed by this request. */
    List<String> markRead(UUID recipient, Collection<String> ids, Instant now);

    /** Marks an owned unread item by its producer key; empty if absent or already read. */
    Optional<String> markReadByDedupeKey(UUID recipient, String dedupeKey, Instant now);

    void deleteInbox(UUID recipient);

    int purgeBefore(Instant cutoff, int limit);
}
