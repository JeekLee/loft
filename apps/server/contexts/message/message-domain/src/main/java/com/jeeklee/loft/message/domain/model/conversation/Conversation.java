package com.jeeklee.loft.message.domain.model.conversation;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.message.MessageId;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One conversation per unordered pair, created lazily by the first send ({@code initiator}). {@code lastMessageId} is
 * null for a tombstone (the counterpart deleted their account, ruling R13); {@code lastMessageAt} stays, so the 90-day
 * purge removes it in time.
 */
@CheckReturnValue
public record Conversation(
        ConversationId id,
        ConversationPair pair,
        UserId initiator,
        Instant createdAt,
        Instant lastMessageAt,
        @Nullable MessageId lastMessageId) {
    public Conversation {
        Objects.requireNonNull(id);
        Objects.requireNonNull(pair);
        Objects.requireNonNull(initiator);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(lastMessageAt);
        if (!pair.contains(initiator)) throw new IllegalArgumentException("initiator must be in the pair");
    }
}
