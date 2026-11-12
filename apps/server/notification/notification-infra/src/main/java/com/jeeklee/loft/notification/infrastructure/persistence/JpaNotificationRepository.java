package com.jeeklee.loft.notification.infrastructure.persistence;

import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

interface JpaNotificationRepository extends JpaRepository<NotificationJpaEntity, String> {
    Optional<NotificationJpaEntity> findByRecipientAndId(UUID recipient, String id);

    @Query(
            "select n from NotificationJpaEntity n where n.recipient=:recipient and n.createdAt>:cutoff order by n.createdAt desc,n.id desc")
    List<NotificationJpaEntity> first(UUID recipient, Instant cutoff, Pageable pageable);

    @Query(
            "select n from NotificationJpaEntity n where n.recipient=:recipient and n.createdAt>:cutoff and (n.createdAt<:beforeAt or (n.createdAt=:beforeAt and n.id<:beforeId)) order by n.createdAt desc,n.id desc")
    List<NotificationJpaEntity> before(
            UUID recipient, Instant cutoff, Instant beforeAt, String beforeId, Pageable pageable);

    @Query(
            "select n from NotificationJpaEntity n where n.recipient=:recipient and n.id in :ids and n.createdAt>:cutoff order by n.createdAt desc,n.id desc")
    List<NotificationJpaEntity> items(UUID recipient, Collection<String> ids, Instant cutoff);

    @Query(
            "select count(n) from NotificationJpaEntity n where n.recipient=:recipient and n.createdAt>:cutoff and n.readAt is null")
    long unread(UUID recipient, Instant cutoff);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
            "update NotificationJpaEntity n set n.readAt=:now where n.recipient=:recipient and n.id in :ids and n.readAt is null")
    void markRead(UUID recipient, Collection<String> ids, Instant now);

    @Modifying
    @Query("delete from NotificationJpaEntity n where n.recipient=:recipient")
    void deleteInbox(UUID recipient);
}
