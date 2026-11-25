package com.jeeklee.loft.notification.domain.model.notification;

import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public sealed interface NotificationPayload {
    record Studio(
            @NonNull String studioName,
            @Nullable Integer floor,
            @Nullable Integer slot,
            @Nullable String reason) implements NotificationPayload {
        public Studio {
            if ((floor == null) != (slot == null)) throw new IllegalArgumentException("location must be paired");
        }
    }

    record FriendRequest(@NonNull FriendRequestState state) implements NotificationPayload {}

    record FriendAccepted() implements NotificationPayload {}

    /**
     * A friend's perform in their allocated studio (M22 R17): where it is, which queue item it follows and whether it
     * is still live. A re-point (R18) replaces the whole payload; an end only clears {@code live}.
     */
    record Perform(
            @NonNull String studioId,
            int floor,
            int slot,
            @NonNull String itemId,
            boolean live) implements NotificationPayload {
        public Perform {
            if (floor < 1 || slot < 1) throw new IllegalArgumentException("perform needs a studio floor and slot");
        }

        public Perform ended() {
            return new Perform(studioId, floor, slot, itemId, false);
        }
    }

    /**
     * Unread messages from one sender (M22 R15): how many, and the newest one's conversation, preview (one line, at
     * most 80 code points) and id. UUIDv7 message ids compare in send order.
     */
    record Message(
            @NonNull String conversationId,
            int count,
            @NonNull String preview,
            @NonNull String lastMessageId) implements NotificationPayload {
        public Message {
            if (count < 1) throw new IllegalArgumentException("a message item counts at least one message");
        }

        /** True when {@code messageId} was sent after the newest message this item knows. */
        public boolean isNewer(String messageId) {
            return messageId.compareTo(lastMessageId) > 0;
        }

        /** One more message: always counted; preview and conversation follow the newest message only. */
        public Message plus(String messageId, String conversationId, String preview) {
            return isNewer(messageId)
                    ? new Message(conversationId, count + 1, preview, messageId)
                    : new Message(this.conversationId, count + 1, this.preview, lastMessageId);
        }
    }
}
