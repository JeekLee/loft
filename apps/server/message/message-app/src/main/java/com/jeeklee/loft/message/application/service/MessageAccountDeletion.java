package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.application.repository.ConversationRepository;
import com.jeeklee.loft.message.domain.model.UserId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * Ruling R13: every message of the deleted user's conversations (sent and received) goes; the counterpart keeps an
 * empty tombstone conversation (pushed after commit) until the 90-day purge. The counterpart keeps no copy.
 */
@Service
public class MessageAccountDeletion {
    private final ConversationRepository conversations;
    private final MessageChanges changes;

    public MessageAccountDeletion(ConversationRepository conversations, MessageChanges changes) {
        this.conversations = conversations;
        this.changes = changes;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UserId user) {
        for (var tombstone : conversations.forget(user)) changes.tombstone(tombstone.conversationId());
    }
}
