package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.Message;
import java.time.Instant;
import java.util.UUID;

public record MessageItem(String id, String conversationId, UUID senderId, String body, Instant createdAt) {
    public static MessageItem of(Message m) {
        return new MessageItem(
                m.id().value(),
                m.conversationId().value(),
                m.senderId().value(),
                m.body().value(),
                m.createdAt());
    }
}
