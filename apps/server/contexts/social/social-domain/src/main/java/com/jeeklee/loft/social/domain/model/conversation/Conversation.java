package com.jeeklee.loft.social.domain.model.conversation;

import com.jeeklee.loft.shared.annotation.CheckReturnValue;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * One conversation per unordered pair, created lazily by the first send ({@code initiator}). {@code lastMessageId} is
 * null for a tombstone (the counterpart deleted their account, ruling R13); {@code lastMessageAt} stays, so the 90-day
 * purge removes it in time.
 */
@CheckReturnValue
public record Conversation(
        @NonNull ConversationId id,
        @NonNull ConversationPair pair,
        @NonNull UserId initiator,
        @NonNull Instant createdAt,
        @NonNull Instant lastMessageAt,
        @Nullable MessageId lastMessageId) {
    public Conversation {
        if (!pair.contains(initiator)) throw new IllegalArgumentException("initiator must be in the pair");
    }
}
