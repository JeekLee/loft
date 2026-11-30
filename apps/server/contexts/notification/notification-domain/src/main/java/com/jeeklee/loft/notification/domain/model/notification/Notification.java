package com.jeeklee.loft.notification.domain.model.notification;

import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record Notification(
        @NonNull NotificationId id,
        @NonNull UserId recipient,
        @NonNull NotificationKind kind,
        @Nullable UserId actor,
        @NonNull NotificationPayload payload,
        @NonNull String dedupeKey,
        @NonNull Instant createdAt,
        @Nullable Instant readAt) {
    public Notification {
        boolean valid = switch (kind) {
            case STUDIO_APPROVED, STUDIO_REJECTED, STUDIO_REVOKED ->
                payload instanceof NotificationPayload.Studio && actor == null;
            case FRIEND_REQUEST_RECEIVED -> payload instanceof NotificationPayload.FriendRequest && actor != null;
            case FRIEND_REQUEST_ACCEPTED -> payload instanceof NotificationPayload.FriendAccepted && actor != null;
            case FRIEND_PERFORM_STARTED -> payload instanceof NotificationPayload.Perform && actor != null;
            case MESSAGE_RECEIVED -> payload instanceof NotificationPayload.Message && actor != null;
        };
        if (!valid) throw new IllegalArgumentException("kind and payload do not match");
    }

    public Notification markRead(Instant now) {
        return readAt == null ? new Notification(id, recipient, kind, actor, payload, dedupeKey, createdAt, now) : this;
    }

    /**
     * Collapses one more message from the same sender into this unread MESSAGE_RECEIVED item (M22 R15): the count
     * grows; a newer message also takes over the preview and moves {@code createdAt} to its send time, so the item
     * sorts to the top and its age is the latest message's.
     */
    public Notification addMessage(String messageId, String conversationId, String preview, Instant sentAt) {
        if (kind != NotificationKind.MESSAGE_RECEIVED || readAt != null)
            throw new IllegalStateException("only an unread message item collapses");
        return mergeMessage(messageId, conversationId, preview, sentAt);
    }

    /** A delayed fact before this aggregate's read boundary updates its contents while retaining the read. */
    public Notification mergeMessage(String messageId, String conversationId, String preview, Instant sentAt) {
        if (kind != NotificationKind.MESSAGE_RECEIVED) throw new IllegalStateException("only a message item collapses");
        var current = (NotificationPayload.Message) payload;
        Instant at = current.isNewer(messageId) ? sentAt : createdAt;
        return new Notification(
                id, recipient, kind, actor, current.plus(messageId, conversationId, preview), dedupeKey, at, readAt);
    }
}
