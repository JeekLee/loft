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
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudioEventInvitationTransactions {
    private final ConversationRepository conversationRepository;
    private final MessageDao messageDao;
    private final SocialMembers socialMembers;
    private final FriendshipQueries friendshipQueries;
    private final BlockDao blockDao;
    private final MessageChanges messageChanges;
    private final MessageIds messageIds;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final com.jeeklee.loft.social.application.port.IntegrationEvents integrationEvents;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean deliver(UserId owner, UUID recipientId, String gatheringId, MessageBody body) {
        var recipient = new UserId(recipientId);
        conversationRepository.lockUsers(List.of(owner, recipient));
        if (socialMembers.onboardedNickname(owner).isEmpty()) return false;
        boolean exists = socialMembers.onboardedNickname(recipient).isPresent();
        boolean self = owner.equals(recipient);
        // Reuse the ordered policy with quota and rate explicitly disabled for invitations.
        var facts = new MessagePolicy.Facts(
                true,
                exists,
                self,
                exists && !self && blockDao.exists(owner, recipient),
                exists && !self && blockDao.exists(recipient, owner),
                exists && !self ? messageDao.setting(recipient) : ReceiveSetting.EVERYONE,
                exists && !self && friendshipQueries.areFriends(owner, recipient),
                new MessagePolicy.Quota(false, false, 0),
                false);
        if (MessagePolicy.refusal(facts).isPresent()) return false;
        var pair = ConversationPair.of(owner, recipient);
        var existing = messageDao.conversationBetween(pair);
        if (existing.isPresent()) {
            var id = existing.get().id();
            if (messageDao.invitedSince(owner, id, clock.instant().minus(Duration.ofHours(24)))) return false;
            if (messageDao.invitationExists(gatheringId, id)) return false;
        }
        var stamp = messageIds.next();
        var conversation = conversationRepository.getOrCreate(pair, owner, messageIds.conversation(), stamp.at());
        var message = new Message(
                messageIds.message(stamp),
                conversation.id(),
                owner,
                body,
                null,
                false,
                stamp.at(),
                MessageKind.GATHERING_INVITE,
                gatheringId);
        conversationRepository.append(message, recipient, clock.instant().minus(Duration.ofDays(90)));
        {
            var fact = new MessageSent(
                    message.id().value(),
                    conversation.id().value(),
                    owner.value(),
                    recipient.value(),
                    message.preview(),
                    message.createdAt());
            integrationEvents.publish(fact);
            applicationEventPublisher.publishEvent(fact);
        }
        messageChanges.sent(conversation.id(), message.id());
        return true;
    }
}
