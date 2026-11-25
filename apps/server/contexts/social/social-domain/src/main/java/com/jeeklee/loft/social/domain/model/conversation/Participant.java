package com.jeeklee.loft.social.domain.model.conversation;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** One side of a conversation: read cursor, denormalised unread count, whether this side ever sent, tombstone flag. */
public record Participant(
        @NonNull ConversationId conversationId,
        @NonNull UserId userId,
        @Nullable MessageId lastReadMessageId,
        int unreadCount,
        boolean hasSent,
        boolean counterpartDeleted) {
    public Participant {
        if (unreadCount < 0) throw new IllegalArgumentException("unread count must not be negative");
    }
}
