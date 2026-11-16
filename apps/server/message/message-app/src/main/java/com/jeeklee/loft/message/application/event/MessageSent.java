package com.jeeklee.loft.message.application.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A message was stored. Published inside the send transaction (consumers that write join it with
 * {@code BEFORE_COMMIT}; a rollback discards it). Not published for an idempotent replay of the same clientId.
 * {@code preview} is one line of at most 80 code points.
 */
public record MessageSent(
        String messageId, String conversationId, UUID senderId, UUID recipientId, String preview, Instant sentAt) {}
