package com.jeeklee.loft.social.application.dto;

import java.util.List;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

/** One participant's {@code MessagesChanged}: their own view of the conversation (ruling R11). */
public record MessagesChange(
        @NonNull ConversationSummary conversation,
        @NonNull List<MessageItem> added,
        @Nullable String counterpartReadUpTo,
        long unreadConversations,
        @NonNull List<Redaction> redacted) {
    public record Redaction(
            @NonNull MessageItem message, @NonNull String preview) {}

    public MessagesChange(
            ConversationSummary conversation,
            List<MessageItem> added,
            @Nullable String counterpartReadUpTo,
            long unreadConversations) {
        this(conversation, added, counterpartReadUpTo, unreadConversations, List.of());
    }
}
