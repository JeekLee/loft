package com.jeeklee.loft.notification.infrastructure.persistence;

import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.Notification;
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
    public void markRead(UUID recipient, Collection<String> ids, Instant now) {
        jpa.markRead(recipient, ids, now);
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
}
