package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageKind;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MessageItem(
        String id,
        String conversationId,
        UUID senderId,
        String body,
        Instant createdAt,
        MessageKind kind,
        @Nullable String gatheringId) {
    public static MessageItem of(Message m) {
        return new MessageItem(
                m.id().value(),
                m.conversationId().value(),
                m.senderId().value(),
                m.body().value(),
                m.createdAt(),
                m.kind(),
                m.gatheringId());
    }
}
