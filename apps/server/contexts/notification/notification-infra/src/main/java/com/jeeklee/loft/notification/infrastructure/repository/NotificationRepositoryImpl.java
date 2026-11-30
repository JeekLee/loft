package com.jeeklee.loft.notification.infrastructure.repository;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.notification.infrastructure.entity.NotificationJpaEntity;
import com.jeeklee.loft.notification.infrastructure.mapper.NotificationEntityMapper;
import com.jeeklee.loft.notification.infrastructure.repository.jpa.JpaNotificationRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class NotificationRepositoryImpl implements NotificationRepository {
    private final JpaNotificationRepository jpaNotificationRepository;
    private final EntityManager entityManager;
    private final NotificationEntityMapper notificationEntityMapper;

    @Override
    public boolean insertIfAbsent(Notification n) {
        return insert(n, null);
    }

    @Override
    public boolean insertPerformIfAbsent(Notification n, Instant friendshipStartedAt) {
        return insert(n, friendshipStartedAt);
    }

    private boolean insert(Notification n, @org.jspecify.annotations.Nullable Instant friendshipStartedAt) {
        return entityManager
                        .createNativeQuery(
                                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at,read_at,perform_friendship_started_at) values (:id,:recipient,:kind,:actor,cast(:payload as jsonb),:dedupe,:created,:read,:friendship) on conflict (dedupe_key) do nothing")
                        .setParameter("id", n.id().value())
                        .setParameter("recipient", n.recipient().value())
                        .setParameter("kind", n.kind().name())
                        .setParameter(
                                "actor", n.actor() == null ? null : n.actor().value())
                        .setParameter("payload", notificationEntityMapper.payload(n.payload()))
                        .setParameter("dedupe", n.dedupeKey())
                        .setParameter("created", n.createdAt())
                        .setParameter("read", n.readAt())
                        .setParameter("friendship", friendshipStartedAt)
                        .executeUpdate()
                == 1;
    }

    @Override
    public Optional<String> closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state) {
        List<?> rows = entityManager
                .createNativeQuery(
                        "update loft.notification set payload=jsonb_build_object('state',:state) where recipient_id=:recipient and dedupe_key=:dedupe and kind='FRIEND_REQUEST_RECEIVED' and payload->>'state'='PENDING' returning id")
                .setParameter("state", state.name())
                .setParameter("recipient", recipient)
                .setParameter("dedupe", dedupeKey)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of((String) rows.getFirst());
    }

    @Override
    public List<String> markRead(UUID recipient, Collection<String> ids, Instant now) {
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<String> changed = entityManager
                .createNativeQuery(
                        "update loft.notification set read_at=:now,read_xid=pg_current_xact_id(),read_snapshot=pg_current_snapshot() where recipient_id=:recipient and id in (:ids) and read_at is null returning id",
                        String.class)
                .setParameter("now", now)
                .setParameter("recipient", recipient)
                .setParameter("ids", ids)
                .getResultList();
        entityManager.clear();
        return List.copyOf(changed);
    }

    @Override
    public void deleteInbox(UUID recipient) {
        jpaNotificationRepository.deleteInbox(recipient);
    }

    @Override
    public int purgeBefore(Instant cutoff, int limit) {
        return entityManager
                .createNativeQuery(
                        "delete from loft.notification where id in (select id from loft.notification where created_at<=:cutoff order by created_at,id limit :limit for update skip locked)")
                .setParameter("cutoff", cutoff)
                .setParameter("limit", limit)
                .executeUpdate();
    }

    // M22 perform alerts. Live items are found through the partial expression index on payload->>'itemId'
    // (notification_perform_live_item_idx), so every "end" query below keeps the predicate it was built for.
    private static final String LIVE_PERFORM = "kind='FRIEND_PERFORM_STARTED' and payload->>'live'='true'";

    @Override
    public Optional<Notification> latestPerform(UUID recipient, UUID actor) {
        @SuppressWarnings("unchecked")
        List<NotificationJpaEntity> rows = entityManager
                .createNativeQuery(
                        "select * from loft.notification where recipient_id=:recipient and actor_id=:actor and kind='FRIEND_PERFORM_STARTED' order by created_at desc,id desc limit 1",
                        NotificationJpaEntity.class)
                .setParameter("recipient", recipient)
                .setParameter("actor", actor)
                .getResultList();
        return rows.stream().findFirst().map(notificationEntityMapper::domain);
    }

    @Override
    public boolean repointPerform(String id, NotificationPayload.Perform payload) {
        return repoint(id, payload, null);
    }

    @Override
    public boolean repointPerform(String id, NotificationPayload.Perform payload, Instant friendshipStartedAt) {
        return repoint(id, payload, friendshipStartedAt);
    }

    private boolean repoint(
            String id,
            NotificationPayload.Perform payload,
            @org.jspecify.annotations.Nullable Instant friendshipStartedAt) {
        entityManager.flush();
        int changed = entityManager
                .createNativeQuery(
                        "update loft.notification set payload=cast(:payload as jsonb),perform_friendship_started_at=:friendship where id=:id and kind='FRIEND_PERFORM_STARTED' and (payload is distinct from cast(:payload as jsonb) or perform_friendship_started_at is distinct from :friendship)")
                .setParameter("payload", notificationEntityMapper.payload(payload))
                .setParameter("friendship", friendshipStartedAt)
                .setParameter("id", id)
                .executeUpdate();
        entityManager.clear();
        return changed == 1;
    }

    @Override
    public List<PerformChange> endPerforms(String itemId) {
        return end(" and payload->>'itemId'=:item", q -> q.setParameter("item", itemId));
    }

    @Override
    public List<PerformChange> endLivePerforms() {
        return end("", q -> {});
    }

    @Override
    public List<PerformChange> endPerformsBetween(UUID a, UUID b) {
        return end(
                " and ((recipient_id=:a and actor_id=:b) or (recipient_id=:b and actor_id=:a))",
                q -> q.setParameter("a", a).setParameter("b", b));
    }

    @Override
    public List<PerformChange> endPerformsOutsideFriendship(UUID a, UUID b, Instant currentFriendship) {
        return end(
                " and perform_friendship_started_at is distinct from :friendship and ((recipient_id=:a and actor_id=:b) or (recipient_id=:b and actor_id=:a))",
                q -> q.setParameter("a", a).setParameter("b", b).setParameter("friendship", currentFriendship));
    }

    private List<PerformChange> end(String filter, java.util.function.Consumer<jakarta.persistence.Query> params) {
        entityManager.flush();
        var query = entityManager.createNativeQuery(
                "update loft.notification set payload=jsonb_set(payload,'{live}','false')" + " where " + LIVE_PERFORM
                        + filter + " returning recipient_id,id");
        params.accept(query);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        entityManager.clear();
        return rows.stream()
                .map(r -> new PerformChange((UUID) r[0], (String) r[1]))
                .toList();
    }

    // M22 R15 message items. "Unread MESSAGE_RECEIVED item of (recipient, actor)" is exactly the predicate of the
    // partial unique index notification_message_unread_uniq, which both finds the row and arbitrates the insert race.
    private static final String UNREAD_MESSAGE =
            "recipient_id=:recipient and actor_id=:actor and kind='MESSAGE_RECEIVED' and read_at is null";

    @Override
    public Optional<Notification> lockUnreadMessage(UUID recipient, UUID actor) {
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<NotificationJpaEntity> rows = entityManager
                .createNativeQuery(
                        "select * from loft.notification where " + UNREAD_MESSAGE + " for update",
                        NotificationJpaEntity.class)
                .setParameter("recipient", recipient)
                .setParameter("actor", actor)
                .getResultList();
        var found = rows.stream().findFirst().map(notificationEntityMapper::domain);
        entityManager.clear();
        return found;
    }

    @Override
    public Optional<Notification> lockMessageReadAfter(
            UUID recipient,
            UUID actor,
            Instant occurredAt,
            @org.jspecify.annotations.Nullable String producerTransactionId) {
        if (producerTransactionId == null) return Optional.empty();
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<NotificationJpaEntity> rows = entityManager
                .createNativeQuery("""
                        select n.* from loft.notification n
                        where n.recipient_id=:recipient and n.actor_id=:actor and n.kind='MESSAGE_RECEIVED'
                        and n.read_at is not null and n.read_snapshot is not null and n.created_at>:cutoff
                        and n.read_xid<>cast(:producer as xid8) and pg_visible_in_snapshot(cast(:producer as xid8),n.read_snapshot)
                        and not exists (
                          select 1 from loft.notification earlier where earlier.recipient_id=n.recipient_id
                          and earlier.actor_id=n.actor_id and earlier.kind='MESSAGE_RECEIVED' and earlier.id<>n.id
                          and earlier.read_at is not null and earlier.read_snapshot is not null and earlier.created_at>:cutoff
                          and pg_visible_in_snapshot(cast(:producer as xid8),earlier.read_snapshot)
                          and earlier.read_xid<>n.read_xid and pg_visible_in_snapshot(earlier.read_xid,n.read_snapshot)
                        ) order by n.id limit 1 for update of n
                        """, NotificationJpaEntity.class)
                .setParameter("recipient", recipient)
                .setParameter("actor", actor)
                .setParameter("producer", producerTransactionId)
                .setParameter("cutoff", occurredAt.minus(java.time.Duration.ofDays(30)))
                .getResultList();
        var found = rows.stream().findFirst().map(notificationEntityMapper::domain);
        entityManager.clear();
        return found;
    }

    @Override
    public boolean insertUnreadMessage(Notification n) {
        return insertUnreadMessage(n, n.createdAt(), null);
    }

    @Override
    public boolean insertUnreadMessage(
            Notification n, Instant occurredAt, @org.jspecify.annotations.Nullable String producerTransactionId) {
        // A concurrent insert of the same (recipient, actor) makes this wait for that transaction; if it commits, this
        // inserts nothing and the caller locks and collapses into that row instead.
        return entityManager
                        .createNativeQuery(
                                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at,read_at,message_started_at,message_producer_xid) values (:id,:recipient,'MESSAGE_RECEIVED',:actor,cast(:payload as jsonb),:dedupe,:created,null,:started,coalesce(cast(:producer as xid8),pg_current_xact_id())) on conflict (recipient_id,actor_id) where kind='MESSAGE_RECEIVED' and read_at is null do nothing")
                        .setParameter("id", n.id().value())
                        .setParameter("recipient", n.recipient().value())
                        .setParameter("actor", Objects.requireNonNull(n.actor()).value())
                        .setParameter("payload", notificationEntityMapper.payload(n.payload()))
                        .setParameter("dedupe", n.dedupeKey())
                        .setParameter("created", n.createdAt())
                        .setParameter("started", occurredAt)
                        .setParameter("producer", producerTransactionId)
                        .executeUpdate()
                == 1;
    }

    @Override
    public void updateMessage(Notification n) {
        int changed = entityManager
                .createNativeQuery(
                        "update loft.notification set payload=cast(:payload as jsonb),created_at=:created where id=:id and kind='MESSAGE_RECEIVED' and read_at is not distinct from :read")
                .setParameter("payload", notificationEntityMapper.payload(n.payload()))
                .setParameter("created", n.createdAt())
                .setParameter("read", n.readAt())
                .setParameter("id", n.id().value())
                .executeUpdate();
        if (changed != 1) throw new IllegalStateException("locked message item disappeared");
    }

    @Override
    public List<String> markUnreadMessagesRead(UUID recipient, UUID actor, Instant now) {
        return markUnreadMessagesRead(recipient, actor, now, null, null);
    }

    @Override
    public List<String> markUnreadMessagesRead(
            UUID recipient,
            UUID actor,
            Instant now,
            @org.jspecify.annotations.Nullable String producerTransactionId,
            @org.jspecify.annotations.Nullable String producerSnapshot) {
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<String> changed = entityManager
                .createNativeQuery("""
                        update loft.notification set read_at=:now,
                        read_xid=coalesce(cast(:producer as xid8),pg_current_xact_id()),
                        read_snapshot=coalesce(cast(:snapshot as pg_snapshot),pg_current_snapshot())
                        where recipient_id=:recipient and actor_id=:actor and kind='MESSAGE_RECEIVED'
                        and (read_at is null or (cast(:producer as xid8) is not null and read_snapshot is not null and read_xid<>cast(:producer as xid8)
                             and pg_visible_in_snapshot(cast(:producer as xid8),read_snapshot)))
                        and (message_producer_xid is null
                             or message_producer_xid=coalesce(cast(:producer as xid8),pg_current_xact_id())
                             or pg_visible_in_snapshot(message_producer_xid,coalesce(cast(:snapshot as pg_snapshot),pg_current_snapshot())))
                        returning id
                        """, String.class)
                .setParameter("now", now)
                .setParameter("recipient", recipient)
                .setParameter("actor", actor)
                .setParameter("producer", producerTransactionId)
                .setParameter("snapshot", producerSnapshot)
                .getResultList();
        entityManager.clear();
        return List.copyOf(changed);
    }

    @Override
    public List<MessageChange> redactMessagePreviews(
            Collection<String> messageIds, Collection<UUID> recipients, String preview) {
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery(
                        "update loft.notification set payload=jsonb_set(payload,'{preview}',to_jsonb(cast(:preview as text))) "
                                + "where recipient_id in (:recipients) and kind='MESSAGE_RECEIVED' and payload->>'lastMessageId' in (:messages) "
                                + "and not exists (select 1 from loft.notification_deleted_user deleted where deleted.user_id=actor_id) "
                                + "and payload->>'preview'<>:preview returning recipient_id,id")
                .setParameter("preview", preview)
                .setParameter("recipients", recipients)
                .setParameter("messages", messageIds)
                .getResultList();
        entityManager.clear();
        return rows.stream()
                .map(r -> new MessageChange((UUID) r[0], (String) r[1]))
                .toList();
    }

    @Override
    public List<MessageChange> forgetMessagePreviews(UUID actor) {
        entityManager.flush();
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager
                .createNativeQuery(
                        "update loft.notification set payload=jsonb_set(payload,'{preview}','\"\"') where actor_id=:actor and kind='MESSAGE_RECEIVED' and payload->>'preview'<>'' returning recipient_id,id")
                .setParameter("actor", actor)
                .getResultList();
        entityManager.clear();
        return rows.stream()
                .map(r -> new MessageChange((UUID) r[0], (String) r[1]))
                .toList();
    }
}
