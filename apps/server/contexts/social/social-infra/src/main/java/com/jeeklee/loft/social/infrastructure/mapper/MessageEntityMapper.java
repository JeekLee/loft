package com.jeeklee.loft.social.infrastructure.mapper;

import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageBody;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.infrastructure.entity.ConversationJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.MessageJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.ParticipantJpaEntity;

public final class MessageEntityMapper {
    private MessageEntityMapper() {}

    public static Conversation domain(ConversationJpaEntity row) {
        String last = row.lastMessageId();
        return new Conversation(
                new ConversationId(row.id()),
                new ConversationPair(new UserId(row.userLow()), new UserId(row.userHigh())),
                new UserId(row.initiator()),
                row.createdAt(),
                row.lastMessageAt(),
                last == null ? null : new MessageId(last));
    }

    public static Participant domain(ParticipantJpaEntity row) {
        String read = row.lastReadMessageId();
        return new Participant(
                new ConversationId(row.conversationId()),
                new UserId(row.userId()),
                read == null ? null : new MessageId(read),
                row.unreadCount(),
                row.hasSent(),
                row.counterpartDeleted());
    }

    public static Message domain(MessageJpaEntity row) {
        return new Message(
                new MessageId(row.id()),
                new ConversationId(row.conversationId()),
                new UserId(row.senderId()),
                MessageBody.stored(row.body()),
                row.clientId(),
                row.countsTowardQuota(),
                row.createdAt(),
                row.kind(),
                row.gatheringId());
    }
}
