package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.event.MessagesRedacted;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** M23 invitation delivery. Knows only an opaque gathering id, never gathering state or tables. */
@Service
public class StudioEventInvitations {
    private final ConversationRepository conversations;
    private final MessageDao dao;
    private final MessageChanges changes;
    private final ApplicationEventPublisher events;
    private final StudioEventInvitationTransactions transactions;

    public StudioEventInvitations(
            ConversationRepository conversations,
            MessageDao dao,
            MessageChanges changes,
            ApplicationEventPublisher events,
            StudioEventInvitationTransactions transactions) {
        this.conversations = conversations;
        this.dao = dao;
        this.changes = changes;
        this.events = events;
        this.transactions = transactions;
    }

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
            boolean sent = transactions.deliver(owner, recipientId, gatheringId, body);
            if (sent) delivered++;
        }
        return delivered;
    }

    /** Joins the takedown transaction; keep the kind/id so a redacted invitation remains a neutral card. */
    @Transactional
    public void redact(String gatheringId) {
        var redacted = conversations.redactInvitations(gatheringId);
        if (redacted.isEmpty()) return;
        var recipients = new LinkedHashSet<UUID>();
        for (var message : redacted) {
            changes.redacted(message.conversationId(), message.id());
            dao.conversation(message.conversationId())
                    .ifPresent(c -> recipients.add(
                            c.pair().counterpartOf(message.senderId()).value()));
        }
        events.publishEvent(new MessagesRedacted(
                redacted.stream().map(m -> m.id().value()).toList(),
                List.copyOf(recipients),
                Message.INVITATION_PREVIEW));
    }
}
