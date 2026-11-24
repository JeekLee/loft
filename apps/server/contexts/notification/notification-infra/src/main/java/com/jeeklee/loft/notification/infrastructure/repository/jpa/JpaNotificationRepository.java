package com.jeeklee.loft.notification.infrastructure.repository.jpa;

import com.jeeklee.loft.notification.infrastructure.entity.NotificationJpaEntity;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface JpaNotificationRepository extends JpaRepository<NotificationJpaEntity, String> {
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

    @Query(
            value =
                    "select * from loft.notification where recipient_id=:recipient and read_at is null and kind in ('STUDIO_APPROVED','STUDIO_REJECTED','STUDIO_REVOKED') and created_at>:cutoff order by created_at asc,id asc limit :limit",
            nativeQuery = true)
    List<NotificationJpaEntity> unreadStudio(UUID recipient, Instant cutoff, int limit);

    @Modifying
    @Query("delete from NotificationJpaEntity n where n.recipient=:recipient")
    void deleteInbox(UUID recipient);
}
