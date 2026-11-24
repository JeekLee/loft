package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.repository.ConversationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageRetentionTransactions {
    private final ConversationRepository conversations;

    public MessageRetentionTransactions(ConversationRepository conversations) {
        this.conversations = conversations;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeMessages(java.time.Instant cutoff, int limit) {
        return conversations.purgeMessages(cutoff, limit);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeConversations(java.time.Instant cutoff, int limit) {
        return conversations.purgeConversations(cutoff, limit);
    }
}
