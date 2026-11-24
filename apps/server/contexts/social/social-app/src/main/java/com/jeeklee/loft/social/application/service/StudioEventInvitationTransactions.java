package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.event.MessageSent;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioEventInvitationTransactions {
    private final ConversationRepository conversations;
    private final MessageDao dao;
    private final SocialMembers members;
    private final FriendshipQueries friendships;
    private final BlockDao blocks;
    private final MessageChanges changes;
    private final MessageIds ids;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public StudioEventInvitationTransactions(
            ConversationRepository conversations,
            MessageDao dao,
            SocialMembers members,
            FriendshipQueries friendships,
            BlockDao blocks,
            MessageChanges changes,
            MessageIds ids,
            ApplicationEventPublisher events,
            Clock clock) {
        this.conversations = conversations;
        this.dao = dao;
        this.members = members;
        this.friendships = friendships;
        this.blocks = blocks;
        this.changes = changes;
        this.ids = ids;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean deliver(UserId owner, UUID recipientId, String gatheringId, MessageBody body) {
        var recipient = new UserId(recipientId);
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
}
