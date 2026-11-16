package com.jeeklee.loft.notification.infrastructure.persistence;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.Notification;
import com.jeeklee.loft.notification.domain.model.NotificationPayload;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
class NotificationRepositoryImpl implements NotificationRepository {
    private final JpaNotificationRepository jpa;
    private final EntityManager em;
    private final NotificationEntityMapper mapper;

    NotificationRepositoryImpl(JpaNotificationRepository jpa, EntityManager em, NotificationEntityMapper mapper) {
        this.jpa = jpa;
        this.em = em;
        this.mapper = mapper;
    }

    @Override
    public boolean insertIfAbsent(Notification n) {
        return em.createNativeQuery(
                                "insert into loft.notification(id,recipient_id,kind,actor_id,payload,dedupe_key,created_at,read_at) values (:id,:recipient,:kind,:actor,cast(:payload as jsonb),:dedupe,:created,:read) on conflict (dedupe_key) do nothing")
                        .setParameter("id", n.id().value())
                        .setParameter("recipient", n.recipient().value())
                        .setParameter("kind", n.kind().name())
                        .setParameter(
                                "actor", n.actor() == null ? null : n.actor().value())
                        .setParameter("payload", mapper.payload(n.payload()))
                        .setParameter("dedupe", n.dedupeKey())
                        .setParameter("created", n.createdAt())
                        .setParameter("read", n.readAt())
                        .executeUpdate()
                == 1;
    }

    @Override
    public Optional<String> closeFriendRequest(UUID recipient, String dedupeKey, FriendRequestState state) {
        List<?> rows = em.createNativeQuery(
                        "update loft.notification set payload=jsonb_build_object('state',:state) where recipient_id=:recipient and dedupe_key=:dedupe and kind='FRIEND_REQUEST_RECEIVED' and payload->>'state'='PENDING' returning id")
                .setParameter("state", state.name())
                .setParameter("recipient", recipient)
                .setParameter("dedupe", dedupeKey)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of((String) rows.getFirst());
    }

    @Override
    public List<String> markRead(UUID recipient, Collection<String> ids, Instant now) {
        em.flush();
        @SuppressWarnings("unchecked")
        List<String> changed = em.createNativeQuery(
                        "update loft.notification set read_at=:now where recipient_id=:recipient and id in (:ids) and read_at is null returning id",
                        String.class)
                .setParameter("now", now)
                .setParameter("recipient", recipient)
                .setParameter("ids", ids)
                .getResultList();
        em.clear();
        return List.copyOf(changed);
    }

    @Override
    public void deleteInbox(UUID recipient) {
        jpa.deleteInbox(recipient);
    }

    @Override
    public int purgeBefore(Instant cutoff, int limit) {
        return em.createNativeQuery(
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
        List<NotificationJpaEntity> rows = em.createNativeQuery(
                        "select * from loft.notification where recipient_id=:recipient and actor_id=:actor and kind='FRIEND_PERFORM_STARTED' order by created_at desc,id desc limit 1",
                        NotificationJpaEntity.class)
                .setParameter("recipient", recipient)
                .setParameter("actor", actor)
                .getResultList();
        return rows.stream().findFirst().map(mapper::domain);
    }

    @Override
    public boolean repointPerform(String id, NotificationPayload.Perform payload) {
        em.flush();
        int changed = em.createNativeQuery(
                        "update loft.notification set payload=cast(:payload as jsonb) where id=:id and kind='FRIEND_PERFORM_STARTED'")
                .setParameter("payload", mapper.payload(payload))
                .setParameter("id", id)
                .executeUpdate();
        em.clear();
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

    private List<PerformChange> end(String filter, java.util.function.Consumer<jakarta.persistence.Query> params) {
        em.flush();
        var query = em.createNativeQuery("update loft.notification set payload=jsonb_set(payload,'{live}','false')"
                + " where " + LIVE_PERFORM + filter + " returning recipient_id,id");
        params.accept(query);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        em.clear();
        return rows.stream()
                .map(r -> new PerformChange((UUID) r[0], (String) r[1]))
                .toList();
    }
}
