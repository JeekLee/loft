package com.jeeklee.loft.social.application.dto;

import com.jeeklee.loft.social.domain.model.message.MessageKind;
import java.time.Instant;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * One conversation from one participant's point of view. {@code canSend}/{@code refusal}: ruling R7 for the viewer →
 * counterpart right now (without the per-minute rate, which is not a standing state).
 */
public record ConversationSummary(
        @NonNull String id,
        @NonNull Counterpart counterpart,
        @Nullable LastMessage lastMessage,
        int unreadCount,
        boolean canSend,
        @Nullable String refusal) {
    public record LastMessage(
            @NonNull String id,
            boolean senderIsMe,
            @NonNull String preview,
            @NonNull Instant createdAt,
            @NonNull MessageKind kind) {}
}
