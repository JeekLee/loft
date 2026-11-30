package com.jeeklee.loft.notification.application.repository;

import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import java.time.Instant;
import java.util.*;

public interface NotificationRepository {
    boolean insertIfAbsent(Notification item);

    boolean insertPerformIfAbsent(Notification item, Instant friendshipStartedAt);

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

    boolean repointPerform(String id, NotificationPayload.Perform payload, Instant friendshipStartedAt);

    /** Live perform items following queue item {@code itemId} become ended. */
    List<PerformChange> endPerforms(String itemId);

    /** Every live perform item becomes ended (boot sweep: stages are in memory). */
    List<PerformChange> endLivePerforms();

    /** Live perform items between {@code a} and {@code b}, either direction, become ended. */
    List<PerformChange> endPerformsBetween(UUID a, UUID b);

    /** End older generations, preserving only alerts attached to the current renewed friendship. */
    List<PerformChange> endPerformsOutsideFriendship(UUID a, UUID b, Instant currentFriendship);

    // M22 R15 message items. At most one unread MESSAGE_RECEIVED item per (recipient, actor): the database enforces it
    // (partial unique index notification_message_unread_uniq), so two concurrent sends cannot both insert one.

    /** The unread MESSAGE_RECEIVED item of {@code recipient} about {@code actor}, row-locked until commit. */
    Optional<Notification> lockUnreadMessage(UUID recipient, UUID actor);

    /** Earliest retained read aggregate whose captured snapshot sees this producer transaction committed. */
    Optional<Notification> lockMessageReadAfter(
            UUID recipient,
            UUID actor,
            Instant occurredAt,
            @org.jspecify.annotations.Nullable String producerTransactionId);

    /** Inserts {@code item} unless an unread message item of the same (recipient, actor) exists (then false). */
    boolean insertUnreadMessage(Notification item);

    boolean insertUnreadMessage(
            Notification item, Instant occurredAt, @org.jspecify.annotations.Nullable String producerTransactionId);

    /** Stores the payload and {@code createdAt} of a locked message item, preserving its read state. */
    void updateMessage(Notification item);

    /** Applies a logical conversation read, restoring an earlier boundary if delivery was overtaken; returns changed IDs. */
    List<String> markUnreadMessagesRead(UUID recipient, UUID actor, Instant now);

    List<String> markUnreadMessagesRead(
            UUID recipient,
            UUID actor,
            Instant now,
            @org.jspecify.annotations.Nullable String producerTransactionId,
            @org.jspecify.annotations.Nullable String producerSnapshot);

    /** A message item changed for someone other than the caller: who to push to and which item. */
    record MessageChange(UUID recipient, String id) {}

    /**
     * Blanks the preview of every MESSAGE_RECEIVED item whose actor is {@code actor} (account deletion, ruling R30: the
     * counterpart keeps no copy of a deleted user's messages). Rows, counts and read state stay.
     */
    List<MessageChange> forgetMessagePreviews(UUID actor);

    /** Neutralizes only previews whose current last message was redacted (M23 R28), read items included. */
    List<MessageChange> redactMessagePreviews(
            Collection<String> messageIds, Collection<UUID> recipients, String preview);
}
