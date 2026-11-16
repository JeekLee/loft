package com.jeeklee.loft.message.domain.model;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One message. {@code countsTowardQuota} is fixed at send time (ruling R8): the recipient was not the sender's friend
 * and had never sent in the conversation.
 */
@CheckReturnValue
public record Message(
        MessageId id,
        ConversationId conversationId,
        UserId senderId,
        MessageBody body,
        @Nullable UUID clientId,
        boolean countsTowardQuota,
        Instant createdAt) {
    public Message {
        Objects.requireNonNull(id);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(senderId);
        Objects.requireNonNull(body);
        Objects.requireNonNull(createdAt);
    }
}
