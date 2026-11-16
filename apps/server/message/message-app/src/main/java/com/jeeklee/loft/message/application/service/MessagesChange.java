package com.jeeklee.loft.message.application.service;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** One participant's {@code MessagesChanged}: their own view of the conversation (ruling R11). */
public record MessagesChange(
        ConversationSummary conversation,
        List<MessageItem> added,
        @Nullable String counterpartReadUpTo,
        long unreadConversations) {}
