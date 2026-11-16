package com.jeeklee.loft.notification.application.repository;

import com.jeeklee.loft.notification.domain.model.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.Notification;
import com.jeeklee.loft.notification.domain.model.NotificationPayload;
import java.time.Instant;
import java.util.*;

public interface NotificationRepository {
    boolean insertIfAbsent(Notification item);

    /** Closes only a matching PENDING received item; returns its ID only when changed. */
    Optional<String> closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state);

    /** Atomically marks unread owned rows and returns only IDs changed by this request. */
    List<String> markRead(UUID recipient, Collection<String> ids, Instant now);

    void deleteInbox(UUID recipient);

    int purgeBefore(Instant cutoff, int limit);

    /** A perform item whose live flag changed: who to push to and which item. */
    record PerformChange(UUID recipient, String id) {}

    /** The newest FRIEND_PERFORM_STARTED item of {@code recipient} about {@code actor} (the throttle, M22 R18). */
    Optional<Notification> latestPerform(UUID recipient, UUID actor);

    /** Replaces the payload of perform item {@code id} (a re-point); created_at and read state stay. */
    boolean repointPerform(String id, NotificationPayload.Perform payload);

    /** Live perform items following queue item {@code itemId} become ended. */
    List<PerformChange> endPerforms(String itemId);

    /** Every live perform item becomes ended (boot sweep: stages are in memory). */
    List<PerformChange> endLivePerforms();

    /** Live perform items between {@code a} and {@code b}, either direction, become ended. */
    List<PerformChange> endPerformsBetween(UUID a, UUID b);
}
