package com.jeeklee.loft.social.infrastructure.dao;

import com.jeeklee.loft.social.application.dao.*;
import com.jeeklee.loft.social.application.dto.ListCursor;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.conversation.Conversation;
import com.jeeklee.loft.social.domain.model.conversation.ConversationId;
import com.jeeklee.loft.social.domain.model.conversation.ConversationPair;
import com.jeeklee.loft.social.domain.model.conversation.Participant;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import com.jeeklee.loft.social.infrastructure.entity.ConversationJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.MessageJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.MessageSettingJpaEntity;
import com.jeeklee.loft.social.infrastructure.entity.ParticipantJpaEntity;
import com.jeeklee.loft.social.infrastructure.mapper.MessageEntityMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class MessageDaoImpl implements MessageDao {
    private final EntityManager entityManager;

    @Override
    public Optional<Conversation> conversation(ConversationId id) {
        return first(conversations("select * from loft.conversation where id=:id")
                        .setParameter("id", id.value()))
                .map(r -> MessageEntityMapper.domain((ConversationJpaEntity) r));
    }

    @Override
    public Optional<Conversation> conversationBetween(ConversationPair pair) {
        return first(conversations("select * from loft.conversation where user_low=:low and user_high=:high")
                        .setParameter("low", pair.low().value())
                        .setParameter("high", pair.high().value()))
                .map(r -> MessageEntityMapper.domain((ConversationJpaEntity) r));
    }

    @Override
    public Optional<Participant> participant(ConversationId id, UserId user) {
        return first(entityManager
                        .createNativeQuery(
                                "select * from loft.conversation_participant where conversation_id=:id and user_id=:user",
                                ParticipantJpaEntity.class)
                        .setParameter("id", id.value())
                        .setParameter("user", user.value()))
                .map(r -> MessageEntityMapper.domain((ParticipantJpaEntity) r));
    }

    @Override
    public List<Conversation> conversations(UserId user, Instant cutoff, @Nullable ListCursor before, int limit) {
        String after =
                before == null ? "" : " and (c.last_message_at<:at or (c.last_message_at=:at and c.id<:beforeId))";
        Query q = conversations(
                        "select c.* from loft.conversation c join loft.conversation_participant p on p.conversation_id=c.id where p.user_id=:user and c.last_message_at>:cutoff"
                                + after + " order by c.last_message_at desc,c.id desc limit :limit")
                .setParameter("user", user.value())
                .setParameter("cutoff", cutoff)
                .setParameter("limit", limit);
        if (before != null)
            q.setParameter("at", before.lastMessageAt())
                    .setParameter("beforeId", before.id().value());
        return rows(q).stream()
                .map(r -> MessageEntityMapper.domain((ConversationJpaEntity) r))
                .toList();
    }

    @Override
    public long unreadConversations(UserId user, Instant cutoff) {
        return ((Number) entityManager
                        .createNativeQuery(
                                "select count(*) from loft.conversation_participant p join loft.conversation c on c.id=p.conversation_id where p.user_id=:user and p.unread_count>0 and c.last_message_at>:cutoff")
                        .setParameter("user", user.value())
                        .setParameter("cutoff", cutoff)
                        .getSingleResult())
                .longValue();
    }

    @Override
    public List<Message> thread(ConversationId id, Instant cutoff, @Nullable Message before, int limit) {
        String after = before == null ? "" : " and (created_at<:at or (created_at=:at and id<:beforeId))";
        Query q = entityManager
                .createNativeQuery(
                        "select * from loft.message where conversation_id=:id and created_at>:cutoff" + after
                                + " order by created_at desc,id desc limit :limit",
                        MessageJpaEntity.class)
                .setParameter("id", id.value())
                .setParameter("cutoff", cutoff)
                .setParameter("limit", limit);
        if (before != null)
            q.setParameter("at", before.createdAt())
                    .setParameter("beforeId", before.id().value());
        return rows(q).stream()
                .map(r -> MessageEntityMapper.domain((MessageJpaEntity) r))
                .toList();
    }

    @Override
    public Optional<Message> message(MessageId id) {
        return first(entityManager
                        .createNativeQuery("select * from loft.message where id=:id", MessageJpaEntity.class)
                        .setParameter("id", id.value()))
                .map(r -> MessageEntityMapper.domain((MessageJpaEntity) r));
    }

    @Override
    public Optional<Message> sentWithClientId(UserId sender, UUID clientId) {
        return first(entityManager
                        .createNativeQuery(
                                "select * from loft.message where sender_id=:sender and client_id=:client",
                                MessageJpaEntity.class)
                        .setParameter("sender", sender.value())
                        .setParameter("client", clientId))
                .map(r -> MessageEntityMapper.domain((MessageJpaEntity) r));
    }

    @Override
    public ReceiveSetting setting(UserId user) {
        return first(entityManager
                        .createNativeQuery(
                                "select * from loft.message_setting where user_id=:user", MessageSettingJpaEntity.class)
                        .setParameter("user", user.value()))
                .map(r -> ((MessageSettingJpaEntity) r).receive())
                .orElse(ReceiveSetting.EVERYONE);
    }

    @Override
    public int countedConversations(UserId sender, Instant since) {
        return ((Number) entityManager
                        .createNativeQuery(
                                "select count(distinct conversation_id) from loft.message where sender_id=:sender and counts_toward_quota and created_at>:since")
                        .setParameter("sender", sender.value())
                        .setParameter("since", since)
                        .getSingleResult())
                .intValue();
    }

    @Override
    public boolean counted(UserId sender, ConversationId conversation, Instant since) {
        return Boolean.TRUE.equals(entityManager
                .createNativeQuery(
                        "select exists(select 1 from loft.message where sender_id=:sender and conversation_id=:conversation and counts_toward_quota and created_at>:since)")
                .setParameter("sender", sender.value())
                .setParameter("conversation", conversation.value())
                .setParameter("since", since)
                .getSingleResult());
    }

    @Override
    public boolean invitedSince(UserId sender, ConversationId conversation, Instant since) {
        return Boolean.TRUE.equals(entityManager
                .createNativeQuery("select exists(select 1 from loft.message where "
                        + "sender_id=:s and conversation_id=:c and kind='GATHERING_INVITE' and created_at>:since)")
                .setParameter("s", sender.value())
                .setParameter("c", conversation.value())
                .setParameter("since", since)
                .getSingleResult());
    }

    @Override
    public boolean invitationExists(String gatheringId, ConversationId conversation) {
        return Boolean.TRUE.equals(entityManager
                .createNativeQuery("select exists(select 1 from loft.message where "
                        + "gathering_id=:g and conversation_id=:c and kind='GATHERING_INVITE')")
                .setParameter("g", gatheringId)
                .setParameter("c", conversation.value())
                .getSingleResult());
    }

    private Query conversations(String sql) {
        return entityManager.createNativeQuery(sql, ConversationJpaEntity.class);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> rows(Query q) {
        return q.getResultList();
    }

    private static Optional<Object> first(Query q) {
        var rows = rows(q);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }
}
