package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MessageRetentionTransactions {
    private final ConversationRepository conversationRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeMessages(java.time.Instant cutoff, int limit) {
        return conversationRepository.purgeMessages(cutoff, limit);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int purgeConversations(java.time.Instant cutoff, int limit) {
        return conversationRepository.purgeConversations(cutoff, limit);
    }
}
