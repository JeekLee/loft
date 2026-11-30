package com.jeeklee.loft.social.application.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A message was stored. Its durable fact is recorded inside the send transaction; rollback discards it. Not published for an idempotent replay of the same clientId.
 * {@code preview} is one line of at most 80 code points.
 */
public record MessageSent(
        String messageId, String conversationId, UUID senderId, UUID recipientId, String preview, Instant sentAt) {}
