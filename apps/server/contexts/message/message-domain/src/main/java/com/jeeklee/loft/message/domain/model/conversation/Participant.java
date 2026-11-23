package com.jeeklee.loft.message.domain.model.conversation;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** One side of a conversation: read cursor, denormalised unread count, whether this side ever sent, tombstone flag. */
public record Participant(
        ConversationId conversationId,
        UserId userId,
        @Nullable MessageId lastReadMessageId,
        int unreadCount,
        boolean hasSent,
        boolean counterpartDeleted) {
    public Participant {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(userId);
        if (unreadCount < 0) throw new IllegalArgumentException("unread count must not be negative");
    }
}
