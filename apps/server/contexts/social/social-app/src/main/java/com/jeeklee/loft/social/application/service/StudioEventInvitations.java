package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.event.MessagesRedacted;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** M23 invitation delivery. Knows only an opaque gathering id, never gathering state or tables. */
@Service
@RequiredArgsConstructor
public class StudioEventInvitations {
    private final ConversationRepository conversationRepository;
    private final MessageDao messageDao;
    private final MessageChanges messageChanges;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final com.jeeklee.loft.social.application.port.IntegrationEvents integrationEvents;
    private final StudioEventInvitationTransactions studioEventInvitationTransactions;

    /**
     * One short transaction per distinct recipient: never accumulate user locks across pairs, and release them
     * before the next pair (ADR-0030's global order). Invitations spend no HTTP/send permits or stranger quota.
     */
    public int send(UUID ownerId, String gatheringId, String title, Collection<UUID> recipientIds) {
        var owner = new UserId(ownerId);
        if (!Message.validInvitationTitle(title))
            throw new IllegalArgumentException("invitation title must be one line, 1–40 code points");
        // This is a validated gathering title, not TEXT input: M22's body cleaner must not change its snapshot.
        var body = MessageBody.stored(title);
        int delivered = 0;
        for (UUID recipientId : new LinkedHashSet<>(recipientIds)) {
            boolean sent = studioEventInvitationTransactions.deliver(owner, recipientId, gatheringId, body);
            if (sent) delivered++;
        }
        return delivered;
    }

    /** Joins the takedown transaction; keep the kind/id so a redacted invitation remains a neutral card. */
    @Transactional
    public void redact(String gatheringId) {
        var redacted = conversationRepository.redactInvitations(gatheringId);
        if (redacted.isEmpty()) return;
        var recipients = new LinkedHashSet<UUID>();
        for (var message : redacted) {
            messageChanges.redacted(message.conversationId(), message.id());
            messageDao
                    .conversation(message.conversationId())
                    .ifPresent(c -> recipients.add(
                            c.pair().counterpartOf(message.senderId()).value()));
        }
        var fact = new MessagesRedacted(
                redacted.stream().map(m -> m.id().value()).toList(),
                List.copyOf(recipients),
                Message.INVITATION_PREVIEW);
        integrationEvents.publish(
                fact,
                redacted.stream().map(m -> m.senderId().value()).distinct().toList());
        applicationEventPublisher.publishEvent(fact);
    }
}
