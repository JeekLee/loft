package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.application.dao.BlockDao;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.dto.ConversationSummary;
import com.jeeklee.loft.social.application.dto.Counterpart;
import com.jeeklee.loft.social.application.dto.Recipient;
import com.jeeklee.loft.social.application.port.*;
import com.jeeklee.loft.social.domain.exception.MessageErrorCode;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import com.jeeklee.loft.social.domain.policy.MessagePolicy;
import java.time.*;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Builds a participant's view of a conversation and gathers ruling R7's facts for viewer → counterpart. */
@Component
public class MessageViews {
    static final Duration RETENTION = Duration.ofDays(90);
    static final Duration QUOTA_WINDOW = Duration.ofHours(24);

    private final MessageDao dao;
    private final SocialMembers members;
    private final FriendshipQueries friendships;
    private final BlockDao blocks;
    private final Clock clock;

    public MessageViews(
            MessageDao dao, SocialMembers members, FriendshipQueries friendships, BlockDao blocks, Clock clock) {
        this.dao = dao;
        this.members = members;
        this.friendships = friendships;
        this.blocks = blocks;
        this.clock = clock;
    }

    Instant cutoff() {
        return clock.instant().minus(RETENTION);
    }

    /**
     * Ruling R7's facts for {@code sender} → {@code recipient}, the body and rate aside. {@code conversation}: the
     * pair's existing conversation, if any (the quota needs whether the recipient ever sent in it).
     */
    MessagePolicy.Facts facts(UserId sender, UserId recipient, @Nullable Conversation conversation) {
        boolean exists = members.onboardedNickname(recipient).isPresent();
        boolean self = sender.equals(recipient);
        var none = new MessagePolicy.Quota(false, false, 0);
        if (!exists || self)
            return new MessagePolicy.Facts(
                    true, exists, self, false, false, ReceiveSetting.EVERYONE, false, none, false);
        boolean friends = friendships.areFriends(sender, recipient);
        boolean recipientSent = conversation != null
                && dao.participant(conversation.id(), recipient)
                        .map(Participant::hasSent)
                        .orElse(false);
        boolean wouldCount = !friends && !recipientSent;
        MessagePolicy.Quota quota = none;
        if (wouldCount) {
            Instant since = clock.instant().minus(QUOTA_WINDOW);
            boolean already = conversation != null && dao.counted(sender, conversation.id(), since);
            quota = new MessagePolicy.Quota(true, already, already ? 0 : dao.countedConversations(sender, since));
        }
        return new MessagePolicy.Facts(
                true,
                true,
                false,
                blocks.exists(sender, recipient),
                blocks.exists(recipient, sender),
                dao.setting(recipient),
                friends,
                quota,
                false);
    }

    /** Whether {@code user} is an onboarded account right now. */
    boolean exists(UserId user) {
        return members.onboardedNickname(user).isPresent();
    }

    public Counterpart counterpart(UserId viewer, UserId other, boolean knownDeleted) {
        Optional<SocialMembers.Nickname> member = knownDeleted ? Optional.empty() : members.onboardedNickname(other);
        if (member.isEmpty()) return new Counterpart(other.value(), null, null, false, true);
        return new Counterpart(
                other.value(), member.get().name(), member.get().tag(), friendships.areFriends(viewer, other), false);
    }

    /**
     * Ruling R7/R33: {@code viewer} → {@code counterpart} reachability right now (rate aside), with or without a
     * conversation between them; a deleted counterpart is MSG-002.
     */
    public Recipient recipient(UserId viewer, Counterpart counterpart, @Nullable Conversation conversation) {
        Optional<MessageErrorCode> refusal = counterpart.deleted()
                ? Optional.of(MessageErrorCode.RECIPIENT_NOT_FOUND)
                : MessagePolicy.refusal(facts(viewer, new UserId(counterpart.userId()), conversation));
        return new Recipient(
                counterpart,
                refusal.isEmpty(),
                refusal.map(MessageErrorCode::getCode).orElse(null));
    }

    /** {@code viewer}'s summary of {@code conversation}; {@code viewer} must be a participant. */
    public ConversationSummary summary(UserId viewer, Conversation conversation) {
        Participant me = dao.participant(conversation.id(), viewer)
                .orElseThrow(() -> new IllegalStateException("not a participant"));
        UserId other = conversation.pair().counterpartOf(viewer);
        Counterpart counterpart = counterpart(viewer, other, me.counterpartDeleted());
        ConversationSummary.LastMessage last = null;
        MessageId lastId = conversation.lastMessageId();
        if (lastId != null) {
            Instant cutoff = cutoff();
            last = dao.message(lastId)
                    .filter(m -> m.createdAt().isAfter(cutoff))
                    .map(m -> new ConversationSummary.LastMessage(
                            m.id().value(), m.senderId().equals(viewer), m.preview(), m.createdAt(), m.kind()))
                    .orElse(null);
        }
        // One refusal mapping for summaries and lookups, so the two can never drift apart (W1 re-review m1).
        Recipient reach = recipient(viewer, counterpart, conversation);
        return new ConversationSummary(
                conversation.id().value(), counterpart, last, me.unreadCount(), reach.canSend(), reach.refusal());
    }
}
