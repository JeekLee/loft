package com.jeeklee.loft.social.application.dto;

import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageKind;
import java.time.Instant;
import java.util.UUID;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;

public record MessageItem(
        @NonNull String id,
        @NonNull String conversationId,
        @NonNull UUID senderId,
        @NonNull String body,
        @NonNull Instant createdAt,
        @NonNull MessageKind kind,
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
