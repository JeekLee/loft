package com.jeeklee.loft.social.infrastructure.repository;

import com.jeeklee.loft.social.application.repository.ConversationRepository;
import com.jeeklee.loft.social.application.repository.MessageSettingRepository;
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
import com.jeeklee.loft.social.infrastructure.entity.ParticipantJpaEntity;
import com.jeeklee.loft.social.infrastructure.mapper.MessageEntityMapper;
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
    /** First key of the per-user advisory lock: "MSG\1". */
    static final int USER_LOCK_SPACE = 0x4D534701;

    private final EntityManager em;

    ConversationRepositoryImpl(EntityManager em) {
        this.em = em;
    }

    /**
     * Takes the users' advisory locks in ascending lock-key order ({@code hashtext} of the id, computed by PostgreSQL
     * and sorted there): the order is exact even when two ids' keys collide (a shared key is taken once), so two
     * transactions locking overlapping users can never wait on each other in a cycle.
     */
    @Override
    public void lockUsers(Collection<UserId> users) {
        @SuppressWarnings("unchecked")
        List<Integer> keys = em.createNativeQuery(
                        "select distinct hashtext(u) as k from unnest(cast(:users as text[])) as u order by k",
                        Integer.class)
                .setParameter(
                        "users", users.stream().map(UserId::toString).distinct().toArray(String[]::new))
                .getResultList();
        for (Integer key : keys)
            em.createNativeQuery("select 1 from pg_advisory_xact_lock(:space, :key)")
                    .setParameter("space", USER_LOCK_SPACE)
                    .setParameter("key", key)
                    .getSingleResult();
    }

    @Override
    public Conversation getOrCreate(ConversationPair pair, UserId initiator, ConversationId newId, Instant now) {
        // Lock an existing row first: the purge deletes with "for update skip locked", so it passes a conversation
        // that is being written to; if the purge got it first, this waits for it and then finds nothing.
        var existing = locked(pair);
        if (existing.isPresent()) return existing.get();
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
        return locked(pair).orElseThrow(() -> new IllegalStateException("conversation vanished while being created"));
    }

    @Override
    public List<Message> redactInvitations(String gatheringId) {
        // Level 2 before 3; sends/deletion use the same order. No participant or advisory locks are needed.
        @SuppressWarnings("unchecked")
        List<String> ids = em.createNativeQuery(
                        "select c.id from loft.conversation c where exists "
                                + "(select 1 from loft.message m where m.conversation_id=c.id and m.gathering_id=:g "
                                + "and m.kind='GATHERING_INVITE') order by c.id for update",
                        String.class)
                .setParameter("g", gatheringId)
                .getResultList();
        if (ids.isEmpty()) return List.of();
        @SuppressWarnings("unchecked")
        List<MessageJpaEntity> messages = em.createNativeQuery(
                        "select * from loft.message where gathering_id=:g and kind='GATHERING_INVITE'",
                        MessageJpaEntity.class)
                .setParameter("g", gatheringId)
                .getResultList();
        var redacted = messages.stream().map(MessageEntityMapper::domain).toList();
        em.createNativeQuery("update loft.message set body='' where gathering_id=:g and kind='GATHERING_INVITE'")
                .setParameter("g", gatheringId)
                .executeUpdate();
        em.clear();
        return redacted;
    }

    private Optional<Conversation> locked(ConversationPair pair) {
        @SuppressWarnings("unchecked")
        List<ConversationJpaEntity> rows = em.createNativeQuery(
                        "select * from loft.conversation where user_low=:low and user_high=:high for update",
                        ConversationJpaEntity.class)
                .setParameter("low", pair.low().value())
                .setParameter("high", pair.high().value())
                .getResultList();
        return rows.stream().findFirst().map(MessageEntityMapper::domain);
    }

    @Override
    public void append(Message m, UserId recipient, Instant cutoff) {
        // The conversation row is locked (getOrCreate), so this read is stable.
        boolean quiet = ((Number) em.createNativeQuery(
                                        "select count(*) from loft.conversation where id=:conversation and last_message_at<=:cutoff")
                                .setParameter("conversation", m.conversationId().value())
                                .setParameter("cutoff", cutoff)
                                .getSingleResult())
                        .intValue()
                > 0;
        em.createNativeQuery(
                        "insert into loft.message(id,conversation_id,sender_id,body,client_id,counts_toward_quota,created_at,kind,gathering_id) values (:id,:conversation,:sender,:body,:client,:counts,:at,:kind,:gathering)")
                .setParameter("id", m.id().value())
                .setParameter("conversation", m.conversationId().value())
                .setParameter("sender", m.senderId().value())
                .setParameter("body", m.body().value())
                .setParameter("kind", m.kind().name())
                .setParameter("gathering", m.gatheringId())
                .setParameter("client", m.clientId())
                .setParameter("counts", m.countsTowardQuota())
                .setParameter("at", m.createdAt())
                .executeUpdate();
        lockParticipants(List.of(m.conversationId().value()));
        // Never move the last message back (two senders of one conversation commit in either order).
        em.createNativeQuery(
                        "update loft.conversation set last_message_at=:at,last_message_id=:id where id=:conversation and (last_message_id is null or last_message_id<:id)")
                .setParameter("at", m.createdAt())
                .setParameter("id", m.id().value())
                .setParameter("conversation", m.conversationId().value())
                .executeUpdate();
        em.createNativeQuery(
                        "update loft.conversation_participant set unread_count=unread_count+1 where conversation_id=:conversation and user_id=:recipient and (last_read_message_id is null or last_read_message_id<:id)")
                .setParameter("conversation", m.conversationId().value())
                .setParameter("recipient", recipient.value())
                .setParameter("id", m.id().value())
                .executeUpdate();
        em.createNativeQuery(
                        "update loft.conversation_participant set has_sent=true where conversation_id=:conversation and user_id=:sender and not has_sent")
                .setParameter("conversation", m.conversationId().value())
                .setParameter("sender", m.senderId().value())
                .executeUpdate();
        // Messages older than the cutoff are invisible but may still be counted until the purge reaches them.
        if (quiet) recountUnread(Set.of(m.conversationId().value()), cutoff);
        em.clear();
    }

    /**
     * Locks the conversation rows of {@code conversations} by ascending id (level 2 of ADR-0030's lock order) and
     * returns the ids still there (one the purge deleted meanwhile is gone).
     */
    private List<String> lockConversations(Collection<String> conversations) {
        @SuppressWarnings("unchecked")
        List<String> locked = em.createNativeQuery(
                        "select id from loft.conversation where id in (:ids) order by id for update", String.class)
                .setParameter("ids", conversations)
                .getResultList();
        return locked;
    }

    /**
     * Locks the participant rows of {@code conversations} in one global order (conversation, user). Every writer of
     * several participant rows takes them this way first, so they never deadlock each other, and a recount that runs
     * as the next statement starts from a snapshot taken after the locks (a READ COMMITTED update that waited for a
     * row lock would otherwise recount from its pre-wait snapshot and miss the message that just committed).
     */
    private void lockParticipants(Collection<String> conversations) {
        em.createNativeQuery(
                        "select 1 from loft.conversation_participant where conversation_id in (:ids) order by conversation_id,user_id for update")
                .setParameter("ids", conversations)
                .getResultList();
    }

    private void recountUnread(Collection<String> conversations, Instant cutoff) {
        lockParticipants(conversations);
        em.createNativeQuery(
                        "update loft.conversation_participant p set unread_count=(select count(*) from loft.message m where m.conversation_id=p.conversation_id and m.sender_id<>p.user_id and m.created_at>:cutoff and (p.last_read_message_id is null or m.id>p.last_read_message_id)) where p.conversation_id in (:ids)")
                .setParameter("cutoff", cutoff)
                .setParameter("ids", conversations)
                .executeUpdate();
    }

    @Override
    public Participant markRead(ConversationId id, UserId reader, MessageId upTo, Instant cutoff) {
        // Lock the participant rows first (level 4 of ADR-0030; a read holds no other message lock), even when the
        // cursor will not move: an update that matches no row takes no lock, and the recount would then wait on a
        // concurrent send's row lock and recount from its pre-wait snapshot, overwriting the send's +1 (serverA I1).
        // After the lock, the cursor move and the recount see every committed send, so a +1 is never lost or doubled.
        lockParticipants(List.of(id.value()));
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
        // The one lock order (ADR-0030): advisory → conversation rows → message rows → participant rows.
        // The advisory lock waits for the user's in-flight sends and sends to them; later ones re-check the account
        // under the lock and find it gone.
        lockUsers(List.of(user));
        @SuppressWarnings("unchecked")
        List<String> found = em.createNativeQuery(
                        "select conversation_id from loft.conversation_participant where user_id=:user", String.class)
                .setParameter("user", user.value())
                .getResultList();
        List<Tombstone> tombstones = new ArrayList<>();
        // Conversation rows next: the purge's "skip locked" then passes them; one it already took is waited for while
        // holding nothing else, and is gone afterwards (only the rows still there are handled).
        List<String> ids = found.isEmpty() ? List.of() : lockConversations(found);
        if (!ids.isEmpty()) {
            em.createNativeQuery("delete from loft.message where conversation_id in (:ids)")
                    .setParameter("ids", ids)
                    .executeUpdate();
            lockParticipants(ids);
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
        if (!conversations.isEmpty()) recountUnread(conversations, cutoff);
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
