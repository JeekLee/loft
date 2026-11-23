package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.event.MessageSent;
import com.jeeklee.loft.social.application.event.MessagesRedacted;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import com.jeeklee.loft.social.domain.model.message.MessageKind;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import com.jeeklee.loft.social.domain.policy.MessagePolicy;
import java.time.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** M23 invitation delivery. Knows only an opaque gathering id, never gathering state or tables. */
@Service
public class StudioEventInvitations {
    private final ConversationRepository conversations;
    private final MessageDao dao;
    private final SocialMembers members;
    private final FriendshipQueries friendships;
    private final BlockDao blocks;
    private final MessageChanges changes;
    private final MessageIds ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public StudioEventInvitations(
            ConversationRepository conversations,
            MessageDao dao,
            SocialMembers members,
            FriendshipQueries friendships,
            BlockDao blocks,
            MessageChanges changes,
            MessageIds ids,
            ApplicationEventPublisher events,
            Clock clock,
            PlatformTransactionManager manager) {
        this.conversations = conversations;
        this.dao = dao;
        this.members = members;
        this.friendships = friendships;
        this.blocks = blocks;
        this.changes = changes;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
            boolean sent = Boolean.TRUE.equals(
                    transaction.execute(status -> deliver(owner, new UserId(recipientId), gatheringId, body)));
            if (sent) delivered++;
        }
        return delivered;
    }

    private boolean deliver(UserId owner, UserId recipient, String gatheringId, MessageBody body) {
        conversations.lockUsers(List.of(owner, recipient));
        if (members.onboardedNickname(owner).isEmpty()) return false;
        boolean exists = members.onboardedNickname(recipient).isPresent();
        boolean self = owner.equals(recipient);
        // Reuse the ordered policy with quota and rate explicitly disabled for invitations.
        var facts = new MessagePolicy.Facts(
                true,
                exists,
                self,
                exists && !self && blocks.exists(owner, recipient),
                exists && !self && blocks.exists(recipient, owner),
                exists && !self ? dao.setting(recipient) : ReceiveSetting.EVERYONE,
                exists && !self && friendships.areFriends(owner, recipient),
                new MessagePolicy.Quota(false, false, 0),
                false);
        if (MessagePolicy.refusal(facts).isPresent()) return false;
        var pair = ConversationPair.of(owner, recipient);
        var existing = dao.conversationBetween(pair);
        if (existing.isPresent()) {
            var id = existing.get().id();
            if (dao.invitedSince(owner, id, clock.instant().minus(Duration.ofHours(24)))) return false;
            if (dao.invitationExists(gatheringId, id)) return false;
        }
        var stamp = ids.next();
        var conversation = conversations.getOrCreate(pair, owner, ids.conversation(), stamp.at());
        var message = new Message(
                ids.message(stamp),
                conversation.id(),
                owner,
                body,
                null,
                false,
                stamp.at(),
                MessageKind.GATHERING_INVITE,
                gatheringId);
        conversations.append(message, recipient, clock.instant().minus(Duration.ofDays(90)));
        events.publishEvent(new MessageSent(
                message.id().value(),
                conversation.id().value(),
                owner.value(),
                recipient.value(),
                message.preview(),
                message.createdAt()));
        changes.sent(conversation.id(), message.id());
        return true;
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
