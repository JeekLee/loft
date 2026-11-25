package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.MessageItem;
import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class MessageService {
    private final MessageTransactions messageTransactions;

    public record Sent(MessageItem message, ConversationSummary conversation) {}

    public record ReadResult(long unreadConversations, ConversationSummary conversation) {}

    public Sent sendForCaller(
            String sender, @Nullable String recipientId, @Nullable String body, @Nullable String clientId) {
        return send(UserId.of(sender), recipientId, body, clientId);
    }

    public ReadResult readForCaller(String reader, @Nullable String conversationId, @Nullable String upTo) {
        return read(UserId.of(reader), conversationId, upTo);
    }

    public Sent send(UserId sender, @Nullable String recipientId, @Nullable String body, @Nullable String clientId) {
        return messageTransactions.send(sender, recipientId, body, clientId);
    }

    public ReadResult read(UserId reader, @Nullable String conversationId, @Nullable String upTo) {
        return messageTransactions.read(reader, conversationId, upTo);
    }
}
