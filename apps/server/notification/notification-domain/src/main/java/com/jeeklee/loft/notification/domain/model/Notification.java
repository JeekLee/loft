package com.jeeklee.loft.notification.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

@CheckReturnValue
public record Notification(
        NotificationId id,
        UserId recipient,
        NotificationKind kind,
        @Nullable UserId actor,
        NotificationPayload payload,
        String dedupeKey,
        Instant createdAt,
        @Nullable Instant readAt) {
    public Notification {
        Objects.requireNonNull(id);
        Objects.requireNonNull(recipient);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(payload);
        Objects.requireNonNull(dedupeKey);
        Objects.requireNonNull(createdAt);
        boolean valid = switch (kind) {
            case STUDIO_APPROVED, STUDIO_REJECTED, STUDIO_REVOKED ->
                payload instanceof NotificationPayload.Studio && actor == null;
            case FRIEND_REQUEST_RECEIVED -> payload instanceof NotificationPayload.FriendRequest && actor != null;
            case FRIEND_REQUEST_ACCEPTED -> payload instanceof NotificationPayload.FriendAccepted && actor != null;
            case FRIEND_PERFORM_STARTED -> payload instanceof NotificationPayload.Perform && actor != null;
        };
        if (!valid) throw new IllegalArgumentException("kind and payload do not match");
    }

    public Notification markRead(Instant now) {
        return readAt == null ? new Notification(id, recipient, kind, actor, payload, dedupeKey, createdAt, now) : this;
    }
}
