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
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Builds a participant's view of a conversation and gathers ruling R7's facts for viewer → counterpart. */
@Service
@RequiredArgsConstructor
public class MessageViews {
    static final Duration RETENTION = Duration.ofDays(90);
    static final Duration QUOTA_WINDOW = Duration.ofHours(24);

    private final MessageDao messageDao;
    private final SocialMembers socialMembers;
    private final FriendshipQueries friendshipQueries;
    private final BlockDao blockDao;
    private final Clock clock;

    Instant cutoff() {
        return clock.instant().minus(RETENTION);
    }

    /**
     * Ruling R7's facts for {@code sender} → {@code recipient}, the body and rate aside. {@code conversation}: the
     * pair's existing conversation, if any (the quota needs whether the recipient ever sent in it).
     */
    MessagePolicy.Facts facts(UserId sender, UserId recipient, @Nullable Conversation conversation) {
        boolean exists = socialMembers.onboardedNickname(recipient).isPresent();
        boolean self = sender.equals(recipient);
        var none = new MessagePolicy.Quota(false, false, 0);
        if (!exists || self)
            return new MessagePolicy.Facts(
                    true, exists, self, false, false, ReceiveSetting.EVERYONE, false, none, false);
        boolean friends = friendshipQueries.areFriends(sender, recipient);
        boolean recipientSent = conversation != null
                && messageDao
                        .participant(conversation.id(), recipient)
                        .map(Participant::hasSent)
                        .orElse(false);
        boolean wouldCount = !friends && !recipientSent;
        MessagePolicy.Quota quota = none;
        if (wouldCount) {
            Instant since = clock.instant().minus(QUOTA_WINDOW);
            boolean already = conversation != null && messageDao.counted(sender, conversation.id(), since);
            quota = new MessagePolicy.Quota(
                    true, already, already ? 0 : messageDao.countedConversations(sender, since));
        }
        return new MessagePolicy.Facts(
                true,
                true,
                false,
                blockDao.exists(sender, recipient),
                blockDao.exists(recipient, sender),
                messageDao.setting(recipient),
                friends,
                quota,
                false);
    }

    /** Whether {@code user} is an onboarded account right now. */
    boolean exists(UserId user) {
        return socialMembers.onboardedNickname(user).isPresent();
    }

    public Counterpart counterpart(UserId viewer, UserId other, boolean knownDeleted) {
        Optional<SocialMembers.Nickname> member =
                knownDeleted ? Optional.empty() : socialMembers.onboardedNickname(other);
        if (member.isEmpty()) return new Counterpart(other.value(), null, null, false, true);
        return new Counterpart(
                other.value(),
                member.get().name(),
                member.get().tag(),
                friendshipQueries.areFriends(viewer, other),
                false);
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
        Participant me = messageDao
                .participant(conversation.id(), viewer)
                .orElseThrow(() -> new IllegalStateException("not a participant"));
        UserId other = conversation.pair().counterpartOf(viewer);
        Counterpart counterpart = counterpart(viewer, other, me.counterpartDeleted());
        ConversationSummary.LastMessage last = null;
        MessageId lastId = conversation.lastMessageId();
        if (lastId != null) {
            Instant cutoff = cutoff();
            last = messageDao
                    .message(lastId)
                    .filter(m -> m.createdAt().isAfter(cutoff))
                    .map(m -> new ConversationSummary.LastMessage(
                            m.id().value(),
                            m.senderId().equals(viewer),
                            m.preview(),
                            m.createdAt(),
                            m.kind().name()))
                    .orElse(null);
        }
        // One refusal mapping for summaries and lookups, so the two can never drift apart (W1 re-review m1).
        Recipient reach = recipient(viewer, counterpart, conversation);
        return new ConversationSummary(
                conversation.id().value(), counterpart, last, me.unreadCount(), reach.canSend(), reach.refusal());
    }
}
