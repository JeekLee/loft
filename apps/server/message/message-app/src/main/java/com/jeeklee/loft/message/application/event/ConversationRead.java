package com.jeeklee.loft.message.application.event;

import java.util.UUID;

/**
 * {@code readerId} read a conversation up to {@code upToMessageId} (the reader's cursor after the request; it never
 * moves back). {@code readToLatest}: nothing from {@code counterpartId} is left unread. Published inside the read
 * transaction, once per read request.
 */
public record ConversationRead(
        String conversationId, UUID readerId, UUID counterpartId, String upToMessageId, boolean readToLatest) {}
