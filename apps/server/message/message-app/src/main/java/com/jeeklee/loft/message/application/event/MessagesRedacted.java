package com.jeeklee.loft.message.application.event;

import java.util.*;

/** Invitation takedown, inside the message transaction; inbox previews must no longer reveal the title (M23 R28). */
public record MessagesRedacted(List<String> messageIds, List<UUID> recipientIds, String preview) {
    public MessagesRedacted {
        messageIds = List.copyOf(messageIds);
        recipientIds = List.copyOf(recipientIds);
    }
}
