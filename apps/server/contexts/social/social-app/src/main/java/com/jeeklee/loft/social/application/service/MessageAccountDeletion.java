package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.event.MessagesForgotten;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/**
 * Ruling R13: every message of the deleted user's conversations (sent and received) goes; the counterpart keeps an
 * empty tombstone conversation (pushed after commit) until the 90-day purge. The counterpart keeps no copy: not of the
 * messages, nor of their inbox previews ({@link MessagesForgotten}, ruling R32).
 */
@Service
@RequiredArgsConstructor
public class MessageAccountDeletion {
    private final ConversationRepository conversationRepository;
    private final MessageChanges messageChanges;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final com.jeeklee.loft.social.application.port.IntegrationEvents integrationEvents;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void delete(UserId user) {
        for (var tombstone : conversationRepository.forget(user)) messageChanges.tombstone(tombstone.conversationId());
        // Still under the deleted user's message locks (taken by forget): a send that was in flight has committed its
        // inbox item by now, and every later send is refused, so dropping the previews here leaves no copy behind.
        {
            var fact = new MessagesForgotten(user.value());
            integrationEvents.publish(fact);
            applicationEventPublisher.publishEvent(fact);
        }
    }
}
