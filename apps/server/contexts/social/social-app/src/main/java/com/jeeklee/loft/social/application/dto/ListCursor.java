package com.jeeklee.loft.social.application.dto;

import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import java.time.Instant;
import lombok.NonNull;

/** Position in a conversation list: strictly older than (lastMessageAt, id). */
public record ListCursor(
        @NonNull Instant lastMessageAt, @NonNull ConversationId id) {}
