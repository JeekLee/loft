package com.jeeklee.loft.message.infrastructure.persistence;

import com.jeeklee.loft.message.application.repository.ConversationRepository;
import com.jeeklee.loft.message.application.repository.MessageSettingRepository;
import com.jeeklee.loft.message.domain.model.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;

/**
 * Native SQL over {@code loft.conversation}, {@code conversation_participant}, {@code message} and
 * {@code message_setting}. Every write clears the persistence context so later reads in the same transaction see it.
 */
@Repository
class ConversationRepositoryImpl implements ConversationRepository, MessageSettingRepository {
    /** First key of the sender's advisory lock: "MSG\1". */
    static final int SENDER_LOCK_SPACE = 0x4D534701;

    private final EntityManager em;

    ConversationRepositoryImpl(EntityManager em) {
        this.em = em;
    }

    @Override
    public void lockSender(UserId sender) {
        em.createNativeQuery("select 1 from pg_advisory_xact_lock(:space, hashtext(:sender))")
                .setParameter("space", SENDER_LOCK_SPACE)
                .setParameter("sender", sender.toString())
                .getSingleResult();
    }

    @Override
    public Conversation getOrCreate(ConversationPair pair, UserId initiator, ConversationId newId, Instant now) {
        int created = em.createNativeQuery(
                        "insert into loft.conversation(id,user_low,user_high,initiator_id,created_at,last_message_at) values (:id,:low,:high,:initiator,:now,:now) on conflict (user_low,user_high) do nothing")
                .setParameter("id", newId.value())
                .setParameter("low", pair.low().value())
                .setParameter("high", pair.high().value())
                .setParameter("initiator", initiator.value())
                .setParameter("now", now)
                .executeUpdate();
        // Only the creator adds the participant rows: an existing conversation keeps its rows (a tombstone has one).
        if (created == 1)
            em.createNativeQuery(
                            "insert into loft.conversation_participant(conversation_id,user_id) values (:id,:low),(:id,:high)")
                    .setParameter("id", newId.value())
                    .setParameter("low", pair.low().value())
                    .setParameter("high", pair.high().value())
                    .executeUpdate();
        em.clear();
        // When another transaction created it first, its row is committed by now (the insert waited for it).
        var row = (ConversationJpaEntity) em.createNativeQuery(
                        "select * from loft.conversation where user_low=:low and user_high=:high",
                        ConversationJpaEntity.class)
                .setParameter("low", pair.low().value())
                .setParameter("high", pair.high().value())
                .getSingleResult();
        return MessageEntityMapper.domain(row);
    }

    @Override
    public void append(Message m, UserId recipient) {
        em.createNativeQuery(
                        "insert into loft.message(id,conversation_id,sender_id,body,client_id,counts_toward_quota,created_at) values (:id,:conversation,:sender,:body,:client,:counts,:at)")
                .setParameter("id", m.id().value())
                .setParameter("conversation", m.conversationId().value())
                .setParameter("sender", m.senderId().value())
                .setParameter("body", m.body().value())
                .setParameter("client", m.clientId())
                .setParameter("counts", m.countsTowardQuota())
                .setParameter("at", m.createdAt())
                .executeUpdate();
        // Never move the last message back (two senders of one conversation commit in either order).
        em.createNativeQuery(
                        "update loft.conversation set last_message_at=:at,last_message_id=:id where id=:conversation and (last_message_id is null or last_message_id<:id)")
                .setParameter("at", m.createdAt())
                .setParameter("id", m.id().value())
                .setParameter("conversation", m.conversationId().value())
                .executeUpdate();
        em.createNativeQuery(
                        "update loft.conversation_participant set unread_count=unread_count+1 where conversation_id=:conversation and user_id=:recipient")
                .setParameter("conversation", m.conversationId().value())
                .setParameter("recipient", recipient.value())
                .executeUpdate();
        em.createNativeQuery(
                        "update loft.conversation_participant set has_sent=true where conversation_id=:conversation and user_id=:sender and not has_sent")
                .setParameter("conversation", m.conversationId().value())
                .setParameter("sender", m.senderId().value())
                .executeUpdate();
        em.clear();
    }

    @Override
    public Participant markRead(ConversationId id, UserId reader, MessageId upTo, Instant cutoff) {
        // Statement 1 moves the cursor forward only and takes the row lock; statement 2 then recounts from a fresh
        // snapshot, so a concurrent send's +1 is either counted here or applied after (never lost or doubled).
        em.createNativeQuery(
                        "update loft.conversation_participant set last_read_message_id=:upTo where conversation_id=:id and user_id=:reader and (last_read_message_id is null or last_read_message_id<:upTo)")
                .setParameter("upTo", upTo.value())
                .setParameter("id", id.value())
                .setParameter("reader", reader.value())
                .executeUpdate();
        em.createNativeQuery(
                        "update loft.conversation_participant p set unread_count=(select count(*) from loft.message m where m.conversation_id=p.conversation_id and m.sender_id<>p.user_id and m.created_at>:cutoff and (p.last_read_message_id is null or m.id>p.last_read_message_id)) where p.conversation_id=:id and p.user_id=:reader")
                .setParameter("cutoff", cutoff)
                .setParameter("id", id.value())
                .setParameter("reader", reader.value())
                .executeUpdate();
        em.clear();
        var row = (ParticipantJpaEntity) em.createNativeQuery(
                        "select * from loft.conversation_participant where conversation_id=:id and user_id=:reader",
                        ParticipantJpaEntity.class)
                .setParameter("id", id.value())
                .setParameter("reader", reader.value())
                .getSingleResult();
        return MessageEntityMapper.domain(row);
    }

    @Override
    public List<Tombstone> forget(UserId user) {
        @SuppressWarnings("unchecked")
        List<String> ids = em.createNativeQuery(
                        "select conversation_id from loft.conversation_participant where user_id=:user", String.class)
                .setParameter("user", user.value())
                .getResultList();
        List<Tombstone> tombstones = new ArrayList<>();
        if (!ids.isEmpty()) {
            em.createNativeQuery("delete from loft.message where conversation_id in (:ids)")
                    .setParameter("ids", ids)
                    .executeUpdate();
            @SuppressWarnings("unchecked")
            List<Object[]> left = em.createNativeQuery(
                            "update loft.conversation_participant set counterpart_deleted=true,unread_count=0,last_read_message_id=null where conversation_id in (:ids) and user_id<>:user returning conversation_id,user_id")
                    .setParameter("ids", ids)
                    .setParameter("user", user.value())
                    .getResultList();
            for (Object[] row : left)
                tombstones.add(new Tombstone(new ConversationId((String) row[0]), new UserId((UUID) row[1])));
            em.createNativeQuery("update loft.conversation set last_message_id=null where id in (:ids)")
                    .setParameter("ids", ids)
                    .executeUpdate();
            em.createNativeQuery("delete from loft.conversation_participant where user_id=:user")
                    .setParameter("user", user.value())
                    .executeUpdate();
            em.createNativeQuery(
                            "delete from loft.conversation c where c.id in (:ids) and not exists (select 1 from loft.conversation_participant p where p.conversation_id=c.id)")
                    .setParameter("ids", ids)
                    .executeUpdate();
        }
        em.createNativeQuery("delete from loft.message_setting where user_id=:user")
                .setParameter("user", user.value())
                .executeUpdate();
        em.clear();
        return tombstones;
    }

    @Override
    public int purgeMessages(Instant cutoff, int limit) {
        @SuppressWarnings("unchecked")
        List<String> touched = em.createNativeQuery(
                        "delete from loft.message where id in (select id from loft.message where created_at<=:cutoff order by created_at,id limit :limit for update skip locked) returning conversation_id",
                        String.class)
                .setParameter("cutoff", cutoff)
                .setParameter("limit", limit)
                .getResultList();
        Set<String> conversations = new LinkedHashSet<>(touched);
        if (!conversations.isEmpty())
            em.createNativeQuery(
                            "update loft.conversation_participant p set unread_count=(select count(*) from loft.message m where m.conversation_id=p.conversation_id and m.sender_id<>p.user_id and m.created_at>:cutoff and (p.last_read_message_id is null or m.id>p.last_read_message_id)) where p.conversation_id in (:ids)")
                    .setParameter("cutoff", cutoff)
                    .setParameter("ids", conversations)
                    .executeUpdate();
        em.clear();
        return touched.size();
    }

    @Override
    public int purgeConversations(Instant cutoff, int limit) {
        int deleted = em.createNativeQuery(
                        "delete from loft.conversation where id in (select id from loft.conversation where last_message_at<=:cutoff order by last_message_at,id limit :limit for update skip locked)")
                .setParameter("cutoff", cutoff)
                .setParameter("limit", limit)
                .executeUpdate();
        em.clear();
        return deleted;
    }

    @Override
    public void save(UserId user, ReceiveSetting receive, Instant now) {
        em.createNativeQuery(
                        "insert into loft.message_setting(user_id,receive,updated_at) values (:user,:receive,:now) on conflict (user_id) do update set receive=excluded.receive,updated_at=excluded.updated_at")
                .setParameter("user", user.value())
                .setParameter("receive", receive.name())
                .setParameter("now", now)
                .executeUpdate();
        em.clear();
    }
}
