package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.application.dto.Recipient;
import com.jeeklee.loft.social.domain.model.common.UserId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class MessageQueries {
    private final MessageQueriesTransactions messageQueriesTransactions;

    public record ConversationPage(
            List<ConversationSummary> items,
            long unreadConversations,
            @Nullable String nextBefore) {}

    public record ThreadPage(
            ConversationSummary conversation,
            List<MessageItem> items,
            @Nullable String counterpartReadUpTo,
            @Nullable String nextBefore) {}

    public record WithUser(@Nullable ConversationSummary conversation, Recipient counterpart) {}

    public ConversationPage conversationsForCaller(String user, @Nullable String before, @Nullable String limit) {
        return conversations(UserId.of(user), before, limit);
    }

    public ThreadPage threadForCaller(
            String user, @Nullable String id, @Nullable String before, @Nullable String limit) {
        return thread(UserId.of(user), id, before, limit);
    }

    public WithUser withUserForCaller(String user, @Nullable String userId) {
        return withUser(UserId.of(user), userId);
    }

    public Recipient recipientForCaller(String user, @Nullable String handle) {
        return recipient(UserId.of(user), handle);
    }

    public ConversationPage conversations(UserId user, @Nullable String before, @Nullable String limit) {
        return messageQueriesTransactions.conversations(user, before, limit);
    }

    public ThreadPage thread(
            UserId user, @Nullable String conversationId, @Nullable String before, @Nullable String limit) {
        return messageQueriesTransactions.thread(user, conversationId, before, limit);
    }

    public WithUser withUser(UserId user, @Nullable String userId) {
        return messageQueriesTransactions.withUser(user, userId);
    }

    public Recipient recipient(UserId user, @Nullable String handle) {
        return messageQueriesTransactions.recipient(user, handle);
    }
}
