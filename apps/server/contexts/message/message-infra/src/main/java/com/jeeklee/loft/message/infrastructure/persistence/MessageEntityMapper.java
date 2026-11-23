package com.jeeklee.loft.message.infrastructure.persistence;

import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.message.domain.model.conversation.Conversation;
import com.jeeklee.loft.message.domain.model.conversation.ConversationId;
import com.jeeklee.loft.message.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.message.domain.model.conversation.Participant;
import com.jeeklee.loft.message.domain.model.message.Message;
import com.jeeklee.loft.message.domain.model.message.MessageBody;
import com.jeeklee.loft.message.domain.model.message.MessageId;


final class MessageEntityMapper {
    private MessageEntityMapper() {}

    static Conversation domain(ConversationJpaEntity row) {
        String last = row.lastMessageId();
        return new Conversation(
                new ConversationId(row.id()),
                new ConversationPair(new UserId(row.userLow()), new UserId(row.userHigh())),
                new UserId(row.initiator()),
                row.createdAt(),
                row.lastMessageAt(),
                last == null ? null : new MessageId(last));
    }

    static Participant domain(ParticipantJpaEntity row) {
        String read = row.lastReadMessageId();
        return new Participant(
                new ConversationId(row.conversationId()),
                new UserId(row.userId()),
                read == null ? null : new MessageId(read),
                row.unreadCount(),
                row.hasSent(),
                row.counterpartDeleted());
    }

    static Message domain(MessageJpaEntity row) {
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
