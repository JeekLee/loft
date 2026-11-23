package com.jeeklee.loft.message.application.dao;

import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import java.time.Instant;

/** Position in a conversation list: strictly older than (lastMessageAt, id). */
public record ListCursor(Instant lastMessageAt, ConversationId id) {}
