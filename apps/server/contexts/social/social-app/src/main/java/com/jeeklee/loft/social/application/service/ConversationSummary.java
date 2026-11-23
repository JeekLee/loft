package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.message.MessageKind;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One conversation from one participant's point of view. {@code canSend}/{@code refusal}: ruling R7 for the viewer →
 * counterpart right now (without the per-minute rate, which is not a standing state).
 */
public record ConversationSummary(
        String id,
        Counterpart counterpart,
        @Nullable LastMessage lastMessage,
        int unreadCount,
        boolean canSend,
        @Nullable String refusal) {
    public record LastMessage(String id, boolean senderIsMe, String preview, Instant createdAt, MessageKind kind) {}
}
