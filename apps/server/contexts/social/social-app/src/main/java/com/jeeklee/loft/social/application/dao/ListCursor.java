package com.jeeklee.loft.social.application.dao;

import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import java.time.Instant;

/** Position in a conversation list: strictly older than (lastMessageAt, id). */
public record ListCursor(Instant lastMessageAt, ConversationId id) {}
