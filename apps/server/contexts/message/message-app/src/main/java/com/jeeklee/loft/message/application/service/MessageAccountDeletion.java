package com.jeeklee.loft.message.application.service;

import com.jeeklee.loft.message.application.event.MessagesForgotten;
import com.jeeklee.loft.message.application.repository.ConversationRepository;
import com.jeeklee.loft.message.domain.model.common.UserId;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * Ruling R13: every message of the deleted user's conversations (sent and received) goes; the counterpart keeps an
 * empty tombstone conversation (pushed after commit) until the 90-day purge. The counterpart keeps no copy: not of the
 * messages, nor of their inbox previews ({@link MessagesForgotten}, ruling R32).
 */
@Service
public class MessageAccountDeletion {
    private final ConversationRepository conversations;
    private final MessageChanges changes;
    private final ApplicationEventPublisher events;

    public MessageAccountDeletion(
            ConversationRepository conversations, MessageChanges changes, ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.changes = changes;
        this.events = events;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UserId user) {
        for (var tombstone : conversations.forget(user)) changes.tombstone(tombstone.conversationId());
        // Still under the deleted user's message locks (taken by forget): a send that was in flight has committed its
        // inbox item by now, and every later send is refused, so dropping the previews here leaves no copy behind.
        events.publishEvent(new MessagesForgotten(user.value()));
    }
}
